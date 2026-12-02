import 'dart:math' as math;

import 'package:intl/intl.dart' show DateFormat;
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'stats_format.dart';

/// Resting burn's working as pictures (SPEC FR-TRD-06, DESIGN.md "Show the
/// working"): this week's sum, what's driving it, how it got to today's figure
/// and the last 4 weeks. Words follow the plain-words table: "looks back 7
/// days", never "window".
class BmrWorkingView extends StatelessWidget {
  const BmrWorkingView({super.key, required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context) {
    final b = explanation.bmr!;
    final inputs = explanation.inputs ?? const <InputDay>[];
    final days = explanation.window?.days ?? inputs.length;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _SumCard(b: b, days: days),
        if (b.observed != null) ...[
          const SizedBox(height: TokenLayout.cardGap),
          _DriversCard(b: b, inputs: inputs, days: days),
        ],
        if (_PathCard.hasSteps(b)) ...[
          const SizedBox(height: TokenLayout.cardGap),
          _PathCard(b: b),
        ],
        if ((b.history ?? const []).length > 1) ...[
          const SizedBox(height: TokenLayout.cardGap),
          _HistoryCard(b: b),
        ],
      ],
    );
  }
}

String _kcal(num? value) => StatsFormat.whole(value);

/// Whether this week's sum is below, inside or above the expected range.
int _side(ExplanationBmr b) {
  final sum = b.observed;
  if (sum == null || b.bandLow == null || b.bandHigh == null) return 0;
  if (sum < b.bandLow!) return -1;
  if (sum > b.bandHigh!) return 1;
  return 0;
}

// ---------------------------------------------------------------------------
// This week's sum

class _SumCard extends StatelessWidget {
  const _SumCard({required this.b, required this.days});

  final ExplanationBmr b;
  final int days;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final sum = b.observed;
    final side = _side(b);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingBmrSumHeading(days)),
          const SizedBox(height: TokenSpace.s12),
          if (sum == null)
            Text(
              l10n.workingBmrNoSum(b.gap ?? ''),
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            )
          else ...[
            BmrEquation(b: b),
            const SizedBox(height: TokenSpace.s14),
            _SumBar(b: b),
            const SizedBox(height: TokenSpace.s10),
            Text(
              [
                l10n.workingBmrBarCaption(_kcal(b.meanIntake)),
                if (side < 0) l10n.workingBmrUntrustedLow(_kcal(b.bandLow)),
                if (side > 0) l10n.workingBmrUntrustedHigh(_kcal(b.bandHigh)),
              ].join(' '),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}

/// This week's sum as tiles: eaten − activity − stored = resting burn. Shown
/// on the sheet and at the top of Ask about this figure (FR-TRD-11).
class BmrEquation extends StatelessWidget {
  const BmrEquation({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final sum = b.observed;
    if (sum == null) return const SizedBox.shrink();
    final stored = b.impliedBalance ?? 0;
    final side = _side(b);
    return EquationRow(
      terms: [
        EquationTerm(
          _kcal(b.meanIntake),
          l10n.workingTermEaten,
          TokenColors.entryIn,
        ),
        EquationTerm(
          _kcal(b.meanActive),
          l10n.workingTermActivity,
          TokenColors.entryOut,
        ),
        EquationTerm(
          _kcal(stored.abs()),
          stored >= 0 ? l10n.workingTermStored : l10n.workingTermLost,
          TokenColors.chartWeight,
        ),
      ],
      operators: ['−', stored >= 0 ? '−' : '+'],
      result: EquationTerm(
        _kcal(sum),
        l10n.workingTermResting,
        side == 0 ? TokenColors.accentLight : TokenColors.statusWarning,
      ),
      warning: side != 0,
    );
  }
}

/// One tile of an [EquationRow]: its value, its label and its colour.
class EquationTerm {
  const EquationTerm(this.value, this.label, this.color);

  final String value;
  final String label;
  final Color color;
}

/// An equation as tiles, such as eaten − activity − stored = resting burn.
class EquationRow extends StatelessWidget {
  const EquationRow({
    super.key,
    required this.terms,
    required this.operators,
    required this.result,
    required this.warning,
  });

  final List<EquationTerm> terms;
  final List<String> operators;
  final EquationTerm result;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    final children = <Widget>[];
    for (var i = 0; i < terms.length; i++) {
      children.add(Expanded(child: _TermTile(term: terms[i])));
      children.add(_Operator(i < operators.length ? operators[i] : '='));
    }
    children.removeLast();
    children.add(const _Operator('='));
    children.add(
      Expanded(
        child: _TermTile(term: result, filled: true, warning: warning),
      ),
    );
    return Semantics(
      label: [
        for (var i = 0; i < terms.length; i++)
          '${i == 0 ? '' : '${operators[i - 1] == '+' ? 'plus' : 'minus'} '}${terms[i].value} ${terms[i].label}',
        'equals ${result.value} ${result.label}',
      ].join(', '),
      excludeSemantics: true,
      child: IntrinsicHeight(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: children,
        ),
      ),
    );
  }
}

class _Operator extends StatelessWidget {
  const _Operator(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      width: 14,
      child: Center(
        child: Text(
          text,
          style: TokenText.title.copyWith(color: TokenColors.textMuted),
        ),
      ),
    );
  }
}

class _TermTile extends StatelessWidget {
  const _TermTile({
    required this.term,
    this.filled = false,
    this.warning = false,
  });

  final EquationTerm term;
  final bool filled;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        vertical: TokenSpace.s8,
        horizontal: TokenSpace.s4,
      ),
      decoration: BoxDecoration(
        color: filled
            ? term.color.withValues(alpha: 0.12)
            : TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: Border.all(
          color: term.color.withValues(alpha: filled ? 0.9 : 0.5),
        ),
      ),
      child: Column(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          FittedBox(
            fit: BoxFit.scaleDown,
            child: Text(
              term.value,
              style: TokenText.title.copyWith(color: term.color),
            ),
          ),
          Text(
            term.label,
            textAlign: TextAlign.center,
            style: TokenText.caption.copyWith(
              color: TokenColors.textMuted,
              height: 1.2,
            ),
          ),
        ],
      ),
    );
  }
}

/// Where each day's eaten kcal went: activity, stored as weight and what's
/// left for resting burn, with a dashed outline where resting burn should be
/// when the sum is out of range.
class _SumBar extends StatelessWidget {
  const _SumBar({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      excludeSemantics: true,
      label: l10n.workingBmrBarCaption(_kcal(b.meanIntake)),
      child: SizedBox(
        height: 92,
        child: CustomPaint(
          size: Size.infinite,
          painter: _SumBarPainter(
            b: b,
            eatenLabel: l10n.workingBmrBarEaten(_kcal(b.meanIntake)),
            storedLabel: l10n.workingTermStored,
            shouldNeed: _side(b) < 0
                ? l10n.workingBmrShouldNeed(_kcal(b.bandLow))
                : null,
          ),
        ),
      ),
    );
  }
}

class _SumBarPainter extends CustomPainter {
  _SumBarPainter({
    required this.b,
    required this.eatenLabel,
    required this.storedLabel,
    required this.shouldNeed,
  });

  final ExplanationBmr b;
  final String eatenLabel;
  final String storedLabel;
  final String? shouldNeed;

  @override
  void paint(Canvas canvas, Size size) {
    final eaten = (b.meanIntake ?? 0).toDouble();
    final active = (b.meanActive ?? 0).toDouble();
    final stored = math.max(0.0, (b.impliedBalance ?? 0).toDouble());
    final resting = math.max(0.0, (b.observed ?? 0).toDouble());
    final total = math.max(eaten, active + stored + resting);
    if (total <= 0) return;
    final w = size.width;
    double x(double v) => v / total * w;

    final top = Paint()..color = TokenColors.entryIn;
    canvas.drawRRect(
      RRect.fromLTRBR(0, 4, x(eaten), 16, const Radius.circular(4)),
      top,
    );
    paintWorkingText(
      canvas,
      eatenLabel,
      const Offset(0, 20),
      TokenColors.textMuted,
    );

    const y = 42.0;
    const h = 22.0;
    var at = 0.0;
    final segments = [
      (active, TokenColors.entryOut, StatsFormat.whole(active)),
      (
        stored,
        TokenColors.chartWeight,
        '$storedLabel ${StatsFormat.whole(stored)}',
      ),
      (
        resting,
        _side(b) == 0 ? TokenColors.accentLight : TokenColors.statusWarning,
        '',
      ),
    ];
    for (final (value, color, label) in segments) {
      if (value <= 0) continue;
      final rect = RRect.fromLTRBR(
        x(at),
        y,
        math.max(x(at) + 3, x(at + value) - 1.5),
        y + h,
        const Radius.circular(4),
      );
      canvas.drawRRect(rect, Paint()..color = color);
      if (label.isNotEmpty) {
        paintWorkingText(
          canvas,
          label,
          Offset(x(at) + 6, y + 4),
          TokenColors.textOnGradient,
          maxWidth: math.max(0, x(value) - 10),
          bold: true,
        );
      }
      at += value;
    }
    if (shouldNeed != null && b.bandLow != null) {
      final need = b.bandLow!.toDouble();
      final rect = Rect.fromLTRB(math.max(0, w - x(need)), y - 3, w, y + h + 3);
      _dashedRect(canvas, rect, TokenColors.textPrimary);
      paintWorkingText(
        canvas,
        shouldNeed!,
        Offset(0, y + h + 8),
        TokenColors.textPrimary,
        alignRight: true,
        width: w,
      );
    }
  }

  @override
  bool shouldRepaint(_SumBarPainter old) => old.b != b;
}

// ---------------------------------------------------------------------------
// What's driving it

class _DriversCard extends StatelessWidget {
  const _DriversCard({
    required this.b,
    required this.inputs,
    required this.days,
  });

  final ExplanationBmr b;
  final List<InputDay> inputs;
  final int days;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final lookBack = b.lookBack ?? const <BmrLookBack>[];
    final sums = [
      for (final r in lookBack)
        if (r.sum != null) r.sum!.toDouble(),
    ];
    final stored = (b.impliedBalance ?? 0).toDouble();
    final span = (b.trendSpanDays ?? days).clamp(1, 1000);
    final kgADay = (b.trendChange ?? 0).abs() / span;
    final fast = kgADay >= 0.1;
    final mixShare = 1 - (b.lambda ?? 1).toDouble();
    final drivers = <_Driver>[
      if (sums.length > 1)
        _Driver(
          impact: sums.reduce(math.max) - sums.reduce(math.min),
          title: l10n.workingLookBackTitle(days),
          why: l10n.workingLookBackWhy,
          chart: _LookBackBars(rows: lookBack, b: b),
          note: l10n.workingLookBackNote,
        ),
      if (b.trendChange != null)
        _Driver(
          impact: stored.abs(),
          title: (b.trendChange ?? 0) >= 0
              ? l10n.workingWeightRose(StatsFormat.twoDp(b.trendChange!.abs()))
              : l10n.workingWeightFell(StatsFormat.twoDp(b.trendChange!.abs())),
          why: fast
              ? l10n.workingWeightFast(StatsFormat.twoDp(kgADay))
              : l10n.workingWeightWhy,
          chart: _WeightChart(inputs: inputs, b: b),
          chip: fast ? l10n.workingDriverLikelyWater : null,
        ),
      _Driver(
        impact:
            mixShare *
            ((b.prior ?? 0) - (b.observedUsed ?? b.prior ?? 0))
                .abs()
                .toDouble(),
        title: l10n.workingLoggedTitle(
          inputs.where((d) => (d.weight ?? 0) > 0).length,
          inputs.length,
        ),
        why: l10n.workingLoggedWhy(
          StatsFormat.percent(b.coverage),
          StatsFormat.percent(b.minCoverage),
        ),
        chart: _DaySquares(inputs: inputs),
        note: l10n.workingLoggedKey,
      ),
    ]..sort((a, c) => c.impact.compareTo(a.impact));

    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingDriversHeading),
          for (var i = 0; i < drivers.length; i++)
            _DriverRow(
              driver: drivers[i],
              first: i == 0,
              effect: i == 0
                  ? l10n.workingDriverBiggest
                  : drivers[i].impact >= 50
                  ? l10n.workingDriverSome
                  : l10n.workingDriverLittle,
              strong: i == 0,
            ),
        ],
      ),
    );
  }
}

class _Driver {
  _Driver({
    required this.impact,
    required this.title,
    required this.why,
    required this.chart,
    this.note,
    this.chip,
  });

  final double impact;
  final String title;
  final String why;
  final Widget chart;
  final String? note;

  /// A label that replaces the effect, such as "Likely water".
  final String? chip;
}

class _DriverRow extends StatelessWidget {
  const _DriverRow({
    required this.driver,
    required this.first,
    required this.effect,
    required this.strong,
  });

  final _Driver driver;
  final bool first;
  final String effect;
  final bool strong;

  @override
  Widget build(BuildContext context) {
    final warn = strong || driver.chip != null;
    final color = warn ? TokenColors.statusWarning : TokenColors.accentLight;
    return Container(
      margin: EdgeInsets.only(top: first ? TokenSpace.s8 : TokenSpace.s14),
      padding: EdgeInsets.only(top: first ? 0 : TokenSpace.s14),
      decoration: first
          ? null
          : const BoxDecoration(
              border: Border(top: BorderSide(color: TokenColors.borderGlass)),
            ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                child: Semantics(
                  header: true,
                  child: Text(driver.title, style: TokenText.title),
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              Container(
                padding: const EdgeInsets.symmetric(
                  horizontal: TokenSpace.s8,
                  vertical: 3,
                ),
                decoration: BoxDecoration(
                  color: color.withValues(alpha: 0.14),
                  borderRadius: BorderRadius.circular(TokenRadius.pill),
                  border: Border.all(color: color.withValues(alpha: 0.5)),
                ),
                child: Text(
                  driver.chip ?? effect,
                  style: TokenText.caption.copyWith(
                    color: color,
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            driver.why,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s8),
          driver.chart,
          if (driver.note != null) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(
              driver.note!,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}

/// The sum worked out looking back other numbers of days: a bar of what's
/// stored a day for each, and the resting burn it leaves.
class _LookBackBars extends StatelessWidget {
  const _LookBackBars({required this.rows, required this.b});

  final List<BmrLookBack> rows;
  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final most = rows.fold<double>(
      1,
      (m, r) => math.max(m, (r.stored ?? 0).abs().toDouble()),
    );
    return Column(
      children: [
        Row(
          children: [
            const SizedBox(width: 96),
            Expanded(
              child: Text(
                l10n.workingLookBackStored,
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ),
            Text(
              l10n.workingLookBackResting,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ),
        for (final r in rows) _lookBackRow(context, l10n, r, most),
      ],
    );
  }

  Widget _lookBackRow(
    BuildContext context,
    AppLocalizations l10n,
    BmrLookBack r,
    double most,
  ) {
    final yours = r.yours ?? false;
    final stored = (r.stored ?? 0).toDouble();
    final sum = r.sum;
    final out =
        sum != null &&
        b.bandLow != null &&
        b.bandHigh != null &&
        (sum < b.bandLow! || sum > b.bandHigh!);
    final label = yours
        ? l10n.workingLookBackYours(r.days ?? 0)
        : l10n.workingLookBackDays(r.days ?? 0);
    return Semantics(
      excludeSemantics: true,
      label:
          '$label: ${StatsFormat.whole(stored)} ${l10n.workingLookBackStored}, '
          '${StatsFormat.whole(sum)} ${l10n.workingLookBackResting}',
      child: Padding(
        padding: const EdgeInsets.only(top: TokenSpace.s8),
        child: Row(
          children: [
            SizedBox(
              width: 96,
              child: Text(
                label,
                style: TokenText.bodyS.copyWith(
                  fontWeight: yours ? FontWeight.w600 : FontWeight.w400,
                  color: yours
                      ? TokenColors.textPrimary
                      : TokenColors.textMuted,
                ),
              ),
            ),
            Expanded(
              child: LayoutBuilder(
                builder: (context, c) {
                  final width = math.max(
                    3.0,
                    (c.maxWidth - 48) * stored.abs() / most,
                  );
                  return Row(
                    children: [
                      Container(
                        width: width,
                        height: 18,
                        decoration: BoxDecoration(
                          color: TokenColors.chartWeight.withValues(
                            alpha: yours ? 0.9 : 0.45,
                          ),
                          borderRadius: BorderRadius.circular(4),
                        ),
                      ),
                      const SizedBox(width: TokenSpace.s4),
                      Text(
                        StatsFormat.whole(stored),
                        style: TokenText.caption.copyWith(
                          color: TokenColors.textMuted,
                        ),
                      ),
                    ],
                  );
                },
              ),
            ),
            SizedBox(
              width: 56,
              child: Text(
                StatsFormat.whole(sum),
                textAlign: TextAlign.right,
                style: TokenText.bodyS.copyWith(
                  fontWeight: yours ? FontWeight.w700 : FontWeight.w400,
                  color: out && yours
                      ? TokenColors.statusWarning
                      : TokenColors.textPrimary,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// The days it looked back over: logged, filled in later, or missing.
class _DaySquares extends StatelessWidget {
  const _DaySquares({required this.inputs});

  final List<InputDay> inputs;

  @override
  Widget build(BuildContext context) {
    final weekday = DateFormat('E', 'en_AU');
    final compact = inputs.length > 14;
    final squares = [
      for (final d in inputs)
        _DaySquare(
          weight: (d.weight ?? 0).toDouble(),
          label: compact || d.date == null
              ? ''
              : weekday.format(ApiDate.parse(d.date!)).substring(0, 1),
        ),
    ];
    if (!compact) {
      return Row(
        children: [
          for (var i = 0; i < squares.length; i++) ...[
            if (i > 0) const SizedBox(width: 6),
            Expanded(child: squares[i]),
          ],
        ],
      );
    }
    return Wrap(
      spacing: 4,
      runSpacing: 4,
      children: [
        for (final s in squares) SizedBox(width: 16, height: 16, child: s),
      ],
    );
  }
}

class _DaySquare extends StatelessWidget {
  const _DaySquare({required this.weight, required this.label});

  final double weight;
  final String label;

  @override
  Widget build(BuildContext context) {
    final logged = weight >= 1;
    final later = weight > 0 && weight < 1;
    return CustomPaint(
      painter: later || weight == 0
          ? _DashedBorderPainter(
              color: later
                  ? TokenColors.textMuted
                  : TokenColors.textMuted.withValues(alpha: 0.35),
            )
          : null,
      child: Container(
        height: label.isEmpty ? 16 : 30,
        decoration: BoxDecoration(
          color: logged ? TokenColors.entryIn.withValues(alpha: 0.25) : null,
          borderRadius: BorderRadius.circular(8),
        ),
        alignment: Alignment.center,
        child: Text(
          label,
          style: TokenText.caption.copyWith(
            color: weight == 0
                ? TokenColors.textMuted.withValues(alpha: 0.6)
                : TokenColors.textMuted,
          ),
        ),
      ),
    );
  }
}

class _DashedBorderPainter extends CustomPainter {
  _DashedBorderPainter({required this.color});

  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    _dashedRect(canvas, Offset.zero & size, color, radius: 8, inset: 0.75);
  }

  @override
  bool shouldRepaint(_DashedBorderPainter old) => old.color != color;
}

/// Weigh-ins as dots and the smoothed weight as a line over the days it looks
/// back, from the day the change is measured from.
class _WeightChart extends StatelessWidget {
  const _WeightChart({required this.inputs, required this.b});

  final List<InputDay> inputs;
  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      excludeSemantics: true,
      label: l10n.workingChartLabel(
        (b.trendChange ?? 0) >= 0
            ? l10n.workingWeightRose(
                StatsFormat.twoDp((b.trendChange ?? 0).abs()),
              )
            : l10n.workingWeightFell(
                StatsFormat.twoDp((b.trendChange ?? 0).abs()),
              ),
      ),
      child: SizedBox(
        height: 140,
        child: CustomPaint(
          size: Size.infinite,
          painter: _WeightPainter(inputs: inputs, b: b),
        ),
      ),
    );
  }
}

class _WeightPainter extends CustomPainter {
  _WeightPainter({required this.inputs, required this.b});

  final List<InputDay> inputs;
  final ExplanationBmr b;

  @override
  void paint(Canvas canvas, Size size) {
    final dates = <DateTime>[];
    final trend = <(DateTime, double)>[];
    final weighIns = <(DateTime, double)>[];
    if (b.trendFrom != null && b.trendStart != null) {
      final start = ApiDate.parse(b.trendFrom!);
      trend.add((start, b.trendStart!.toDouble()));
      dates.add(start);
    }
    for (final d in inputs) {
      if (d.date == null) continue;
      final date = ApiDate.parse(d.date!);
      dates.add(date);
      if (d.trend != null) trend.add((date, d.trend!.toDouble()));
      if (d.weighIn != null) weighIns.add((date, d.weighIn!.toDouble()));
    }
    trend.sort((a, c) => a.$1.compareTo(c.$1));
    if (dates.isEmpty || (trend.isEmpty && weighIns.isEmpty)) return;
    dates.sort();
    final first = dates.first;
    final last = dates.last;
    final spanDays = math.max(1, last.difference(first).inDays);
    final values = [...trend.map((t) => t.$2), ...weighIns.map((w) => w.$2)];
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    if (hi - lo < 1) {
      final mid = (hi + lo) / 2;
      lo = mid - 0.5;
      hi = mid + 0.5;
    }
    lo = (lo - 0.2).floorToDouble();
    hi = (hi + 0.2).ceilToDouble();

    const left = 44.0;
    const right = 44.0;
    const top = 8.0;
    const bottom = 24.0;
    final w = size.width - left - right;
    final h = size.height - top - bottom;
    double x(DateTime d) => left + w * d.difference(first).inDays / spanDays;
    double y(double v) => top + h - (v - lo) / (hi - lo) * h;

    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    final step = math.max(1, ((hi - lo) / 3).ceil());
    for (var v = lo; v <= hi + 0.001; v += step) {
      canvas.drawLine(Offset(left, y(v)), Offset(left + w, y(v)), grid);
      paintWorkingText(
        canvas,
        '${StatsFormat.whole(v)} kg',
        Offset(0, y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: left - 6,
      );
    }

    // The days it looks back over.
    if (inputs.isNotEmpty && inputs.first.date != null) {
      final from = x(ApiDate.parse(inputs.first.date!));
      canvas.drawRect(
        Rect.fromLTRB(from, top, left + w, top + h),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.07),
      );
    }

    if (trend.length > 1) {
      final path = Path()..moveTo(x(trend.first.$1), y(trend.first.$2));
      for (final t in trend.skip(1)) {
        path.lineTo(x(t.$1), y(t.$2));
      }
      canvas.drawPath(
        path,
        Paint()
          ..color = TokenColors.chartWeight
          ..strokeWidth = 2.5
          ..style = PaintingStyle.stroke
          ..strokeJoin = StrokeJoin.round,
      );
    }
    for (final (date, v) in weighIns) {
      canvas.drawCircle(
        Offset(x(date), y(v)),
        3.5,
        Paint()..color = TokenColors.accentLight,
      );
    }
    if (trend.length > 1) {
      final a = trend.first;
      final z = trend.last;
      final dot = Paint()..color = TokenColors.chartWeight;
      canvas.drawCircle(Offset(x(a.$1), y(a.$2)), 4.5, dot);
      canvas.drawCircle(Offset(x(z.$1), y(z.$2)), 4.5, dot);
      // The change, marked beside the last day.
      final mx = x(z.$1) + 10;
      canvas.drawLine(
        Offset(mx, y(a.$2)),
        Offset(mx, y(z.$2)),
        Paint()
          ..color = TokenColors.chartWeight
          ..strokeWidth = 2,
      );
      paintWorkingText(
        canvas,
        StatsFormat.change(b.trendChange, places: 2),
        Offset(mx + 4, (y(a.$2) + y(z.$2)) / 2 - 7),
        TokenColors.chartWeight,
        bold: true,
      );
    }
    final dayLabel = DateFormat('d MMM', 'en_AU');
    paintWorkingText(
      canvas,
      dayLabel.format(first),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
    );
    paintWorkingText(
      canvas,
      dayLabel.format(last),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
      alignRight: true,
      width: w,
    );
  }

  @override
  bool shouldRepaint(_WeightPainter old) => old.b != b || old.inputs != inputs;
}

// ---------------------------------------------------------------------------
// From this week's sum to today's figure

class _PathCard extends StatelessWidget {
  const _PathCard({required this.b});

  final ExplanationBmr b;

  static bool hasSteps(ExplanationBmr b) =>
      b.estimate != null && (b.observed != null || b.previous != null);

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final steps = <_PathStep>[];
    final side = _side(b);
    if (b.observed != null) {
      steps.add(
        _PathStep(
          b.observed!.toDouble(),
          l10n.workingPathSum(_kcal(b.observed)),
          side < 0
              ? l10n.workingPathBelow
              : side > 0
              ? l10n.workingPathAbove
              : l10n.workingPathInRange,
          side == 0 ? TokenColors.textPrimary : TokenColors.statusWarning,
        ),
      );
      if (b.held ?? false) {
        steps.add(
          _PathStep(
            b.observedUsed!.toDouble(),
            l10n.workingPathHeld(_kcal(b.observedUsed)),
            l10n.workingPathHeldSub,
            TokenColors.textPrimary,
          ),
        );
      }
    }
    final lambda = (b.lambda ?? 1).toDouble();
    if (b.raw != null && b.prior != null && lambda < 1) {
      steps.add(
        _PathStep(
          b.raw!.toDouble(),
          l10n.workingPathMixed(_kcal(b.raw)),
          l10n.workingPathMixedSub(
            StatsFormat.percent(lambda),
            StatsFormat.percent(1 - lambda),
            _kcal(b.prior),
          ),
          TokenColors.accentLight,
        ),
      );
    }
    if (b.previous != null) {
      steps.add(
        _PathStep(
          b.estimate!.toDouble(),
          l10n.workingPathMoved(
            StatsFormat.percent(b.smoothingBeta),
            _kcal(b.estimate),
          ),
          l10n.workingPathMovedSub(_kcal(b.previous)),
          TokenColors.textPrimary,
        ),
      );
    }
    final heading = l10n.workingPathHeading(
      _kcal(b.observed ?? b.raw ?? b.previous),
      _kcal(b.estimate),
    );
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(heading),
          const SizedBox(height: TokenSpace.s8),
          Semantics(
            excludeSemantics: true,
            label: [for (final s in steps) '${s.title}. ${s.sub}'].join(' '),
            child: SizedBox(
              height: steps.length * 56.0 + 34,
              child: CustomPaint(
                size: Size.infinite,
                painter: _PathPainter(
                  steps: steps,
                  b: b,
                  rangeLabel: b.bandLow == null
                      ? null
                      : l10n.workingAxisRange(_kcal(b.bandLow)),
                  startLabel: b.prior == null
                      ? null
                      : l10n.workingAxisStart(_kcal(b.prior)),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _PathStep {
  const _PathStep(this.value, this.title, this.sub, this.color);

  final double value;
  final String title;
  final String sub;
  final Color color;
}

class _PathPainter extends CustomPainter {
  _PathPainter({
    required this.steps,
    required this.b,
    required this.rangeLabel,
    required this.startLabel,
  });

  final List<_PathStep> steps;
  final ExplanationBmr b;
  final String? rangeLabel;
  final String? startLabel;

  static const rowH = 56.0;

  @override
  void paint(Canvas canvas, Size size) {
    if (steps.isEmpty) return;
    final values = [
      ...steps.map((s) => s.value),
      if (b.bandHigh != null) b.bandHigh!.toDouble(),
      if (b.prior != null) b.prior!.toDouble(),
    ];
    final lo = math.min(0.0, values.reduce(math.min));
    final hi = values.reduce(math.max) * 1.05;
    const x0 = 6.0;
    final x1 = size.width - 6;
    double x(double v) => x0 + (v - lo) / (hi - lo) * (x1 - x0);
    final bottom = steps.length * rowH;

    if (b.bandLow != null && b.bandHigh != null) {
      canvas.drawRect(
        Rect.fromLTRB(
          x(b.bandLow!.toDouble()),
          0,
          x(b.bandHigh!.toDouble()),
          bottom - 8,
        ),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.08),
      );
      paintDashedLine(
        canvas,
        Offset(x(b.bandLow!.toDouble()), 0),
        Offset(x(b.bandLow!.toDouble()), bottom - 8),
        TokenColors.chartReference,
      );
    }
    if (b.prior != null) {
      paintDashedLine(
        canvas,
        Offset(x(b.prior!.toDouble()), 0),
        Offset(x(b.prior!.toDouble()), bottom - 8),
        TokenColors.chartReference,
        dash: 1,
        gap: 4,
      );
    }

    Offset? before;
    for (var i = 0; i < steps.length; i++) {
      final s = steps[i];
      final y = i * rowH;
      paintWorkingText(
        canvas,
        '${i + 1}  ${s.title}',
        Offset(x0, y),
        TokenColors.textPrimary,
        bold: true,
      );
      paintWorkingText(
        canvas,
        s.sub,
        Offset(x0 + 16, y + 16),
        TokenColors.textMuted,
        small: true,
        maxWidth: size.width - 30,
      );
      final trackY = y + 40;
      canvas.drawLine(
        Offset(x0, trackY),
        Offset(x1, trackY),
        Paint()
          ..color = TokenColors.surfaceTrack
          ..strokeWidth = 4
          ..strokeCap = StrokeCap.round,
      );
      final at = Offset(x(s.value), trackY);
      if (before != null) {
        paintDashedLine(
          canvas,
          before,
          at,
          TokenColors.textMuted,
          dash: 2,
          gap: 3,
        );
      }
      canvas.drawCircle(at, 7, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 5.5, Paint()..color = s.color);
      before = at;
    }
    paintWorkingText(
      canvas,
      '0',
      Offset(x(0), bottom + 2),
      TokenColors.textMuted,
      small: true,
    );
    if (rangeLabel != null) {
      paintWorkingText(
        canvas,
        rangeLabel!,
        Offset(x(b.bandLow!.toDouble()) - 60, bottom + 16),
        TokenColors.accentLight,
        small: true,
      );
    }
    if (startLabel != null) {
      paintWorkingText(
        canvas,
        startLabel!,
        Offset(0, bottom + 2),
        TokenColors.textMuted,
        small: true,
        alignRight: true,
        width: x1,
      );
    }
  }

  @override
  bool shouldRepaint(_PathPainter old) => old.b != b;
}

// ---------------------------------------------------------------------------
// The last 4 weeks

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingHistoryHeading),
          const SizedBox(height: TokenSpace.s8),
          Semantics(
            excludeSemantics: true,
            label: l10n.workingChartLabel(l10n.workingHistoryCaption),
            child: SizedBox(
              height: 170,
              child: CustomPaint(
                size: Size.infinite,
                painter: _HistoryPainter(
                  b: b,
                  startLabel: b.prior == null
                      ? null
                      : l10n.workingAxisStart(_kcal(b.prior)),
                ),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            l10n.workingHistoryCaption,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

class _HistoryPainter extends CustomPainter {
  _HistoryPainter({required this.b, required this.startLabel});

  final ExplanationBmr b;
  final String? startLabel;

  @override
  void paint(Canvas canvas, Size size) {
    final days = b.history ?? const <BmrHistoryDay>[];
    if (days.length < 2) return;
    final first = ApiDate.parse(days.first.date!);
    final last = ApiDate.parse(days.last.date!);
    final span = math.max(1, last.difference(first).inDays);
    // Each dot is the day's sum as it counted: held where it was held.
    double? counted(BmrHistoryDay d) {
      if (d.observed == null) return null;
      final v = d.observed!.toDouble();
      if (b.bandLow == null || b.bandHigh == null) return v;
      return v.clamp(b.bandLow!.toDouble(), b.bandHigh!.toDouble());
    }

    final values = [
      for (final d in days) ...[
        if (d.estimate != null) d.estimate!.toDouble(),
        if (counted(d) != null) counted(d)!,
      ],
      if (b.prior != null) b.prior!.toDouble(),
      if (b.bandLow != null) b.bandLow!.toDouble(),
    ];
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    lo = ((lo - 50) / 200).floor() * 200.0;
    hi = ((hi + 50) / 200).ceil() * 200.0;

    const left = 44.0;
    const top = 8.0;
    const bottom = 20.0;
    final w = size.width - left - 4;
    final h = size.height - top - bottom;
    double x(DateTime d) => left + w * d.difference(first).inDays / span;
    double y(double v) => top + h - (v - lo) / (hi - lo) * h;

    if (b.bandLow != null && b.bandHigh != null) {
      final yTop = y(math.min(hi, b.bandHigh!.toDouble()));
      final yBottom = y(math.max(lo, b.bandLow!.toDouble()));
      canvas.drawRect(
        Rect.fromLTRB(left, yTop, left + w, yBottom),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.08),
      );
    }
    final grid = Paint()..color = TokenColors.chartGrid;
    for (var v = lo; v <= hi + 0.1; v += 200) {
      canvas.drawLine(Offset(left, y(v)), Offset(left + w, y(v)), grid);
      paintWorkingText(
        canvas,
        StatsFormat.whole(v),
        Offset(0, y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: left - 6,
      );
    }
    if (b.prior != null) {
      final py = y(b.prior!.toDouble());
      paintDashedLine(
        canvas,
        Offset(left, py),
        Offset(left + w, py),
        TokenColors.chartReference,
        dash: 3,
        gap: 5,
      );
      if (startLabel != null) {
        paintWorkingText(
          canvas,
          startLabel!,
          Offset(left, py - 16),
          TokenColors.textMuted,
          small: true,
          alignRight: true,
          width: w,
        );
      }
    }
    for (final d in days) {
      final v = counted(d);
      if (v == null) continue;
      canvas.drawCircle(
        Offset(x(ApiDate.parse(d.date!)), y(v)),
        2.6,
        Paint()
          ..color = (d.held ?? false)
              ? TokenColors.statusWarning
              : TokenColors.accentLight,
      );
    }
    final line = Path();
    var started = false;
    for (final d in days) {
      if (d.estimate == null) continue;
      final p = Offset(x(ApiDate.parse(d.date!)), y(d.estimate!.toDouble()));
      if (started) {
        line.lineTo(p.dx, p.dy);
      } else {
        line.moveTo(p.dx, p.dy);
        started = true;
      }
    }
    canvas.drawPath(
      line,
      Paint()
        ..color = TokenColors.chartWeight
        ..strokeWidth = 2.5
        ..style = PaintingStyle.stroke
        ..strokeJoin = StrokeJoin.round,
    );
    final end = days.lastWhere(
      (d) => d.estimate != null,
      orElse: () => days.last,
    );
    if (end.estimate != null) {
      canvas.drawCircle(
        Offset(x(ApiDate.parse(end.date!)), y(end.estimate!.toDouble())),
        5,
        Paint()..color = TokenColors.chartWeight,
      );
    }
    final dayLabel = DateFormat('d MMM', 'en_AU');
    paintWorkingText(
      canvas,
      dayLabel.format(first),
      Offset(left, top + h + 4),
      TokenColors.textMuted,
      small: true,
    );
    paintWorkingText(
      canvas,
      dayLabel.format(last),
      Offset(left, top + h + 4),
      TokenColors.textMuted,
      small: true,
      alignRight: true,
      width: w,
    );
  }

  @override
  bool shouldRepaint(_HistoryPainter old) => old.b != b;
}

// ---------------------------------------------------------------------------
// Drawing helpers

void paintWorkingText(
  Canvas canvas,
  String text,
  Offset at,
  Color color, {
  bool bold = false,
  bool small = false,
  bool alignRight = false,
  double? width,
  double? maxWidth,
}) {
  final style =
      (small ? TokenText.caption.copyWith(fontSize: 11) : TokenText.caption)
          .copyWith(
            color: color,
            fontWeight: bold ? FontWeight.w600 : FontWeight.w400,
            fontFeatures: const [FontFeature.tabularFigures()],
          );
  final painter = TextPainter(
    text: TextSpan(text: text, style: style),
    textDirection: TextDirection.ltr,
    textAlign: alignRight ? TextAlign.right : TextAlign.left,
    maxLines: 1,
    ellipsis: '…',
  )..layout(maxWidth: maxWidth ?? width ?? double.infinity);
  if (maxWidth != null && painter.width > maxWidth) return;
  final dx = alignRight && width != null
      ? at.dx + width - painter.width
      : at.dx;
  painter.paint(canvas, Offset(dx, at.dy));
}

void paintDashedLine(
  Canvas canvas,
  Offset a,
  Offset b,
  Color color, {
  double dash = 3,
  double gap = 4,
}) {
  final paint = Paint()
    ..color = color
    ..strokeWidth = 1;
  final total = (b - a).distance;
  if (total == 0) return;
  final dir = (b - a) / total;
  for (var d = 0.0; d < total; d += dash + gap) {
    canvas.drawLine(a + dir * d, a + dir * math.min(total, d + dash), paint);
  }
}

void _dashedRect(
  Canvas canvas,
  Rect rect,
  Color color, {
  double radius = 5,
  double inset = 0,
}) {
  final path = Path()
    ..addRRect(
      RRect.fromRectAndRadius(rect.deflate(inset), Radius.circular(radius)),
    );
  final paint = Paint()
    ..color = color
    ..strokeWidth = 1.5
    ..style = PaintingStyle.stroke;
  for (final metric in path.computeMetrics()) {
    for (var d = 0.0; d < metric.length; d += 6) {
      canvas.drawPath(
        metric.extractPath(d, math.min(metric.length, d + 3)),
        paint,
      );
    }
  }
}
