import 'dart:math' as math;

import 'package:intl/intl.dart' show DateFormat;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'stats_format.dart';

/// Resting burn's sheet above the fold (SPEC FR-TRD-06, DESIGN.md "Show the
/// working"): how sure the figure is, why it's that in two lines, anything
/// about the weigh-ins, the one thing to do, and the one equation it's solved
/// from. The server writes the sentences; this lays them out.
class BmrWorkingView extends StatelessWidget {
  const BmrWorkingView({super.key, required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context) {
    final b = explanation.bmr!;
    final notes = b.weighInNotes ?? const <String>[];
    final next = b.next ?? '';
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        BmrConfidenceLine(b: b),
        for (final line in b.why ?? const <String>[]) ...[
          const SizedBox(height: TokenSpace.s10),
          Text(line, style: TokenText.body),
        ],
        for (final note in notes) ...[
          const SizedBox(height: TokenSpace.s10),
          WorkingNote(note),
        ],
        if (next.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s14),
          _Next(next),
        ],
        const SizedBox(height: TokenSpace.s18),
        _EquationCard(b: b),
        // The weigh-ins come up front when there's something to see in them:
        // one left out or worth checking, a change too fast to be fat, a
        // smoothed weight that disagrees. Otherwise they wait in the full
        // working.
        if (_WeighInsCard.upFront(explanation)) ...[
          const SizedBox(height: TokenLayout.cardGap),
          _WeighInsCard(explanation: explanation),
        ],
      ],
    );
  }
}

/// Resting burn's full working, behind a tap: a picture for each term of the
/// equation (the weight change, the days eaten and active are averaged over,
/// and resting itself: what these days say against the figure), then the last
/// 4 weeks.
class BmrFullWorking extends StatelessWidget {
  const BmrFullWorking({super.key, required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context) {
    final b = explanation.bmr!;
    final cards = <Widget>[
      if (!_WeighInsCard.upFront(explanation) &&
          _WeighInsCard.hasData(explanation))
        _WeighInsCard(explanation: explanation),
      if (_DaysCard.days(explanation).isNotEmpty)
        _DaysCard(explanation: explanation),
      if (_ScaleCard.hasData(b)) _ScaleCard(b: b),
      if ((b.history ?? const <BmrHistoryDay>[]).length > 1) _HistoryCard(b: b),
    ];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (var i = 0; i < cards.length; i++) ...[
          if (i > 0) const SizedBox(height: TokenLayout.cardGap),
          cards[i],
        ],
      ],
    );
  }
}

String _kcal(num? value) => StatsFormat.whole(value);

final _dayMonth = DateFormat('d MMM', 'en_AU');

String _day(String? date) =>
    date == null ? '' : _dayMonth.format(ApiDate.parse(date));

/// A date as a whole number of days, so a day is a day whatever the clocks do.
int _dayNumber(DateTime d) =>
    DateTime.utc(d.year, d.month, d.day).millisecondsSinceEpoch ~/ 86400000;

/// Whether what these days say is flagged: too far from the figure to be
/// right, or a figure outside the expected range.
bool _flagged(ExplanationBmr b) => (b.held ?? false) || b.flag != null;

// ---------------------------------------------------------------------------
// How sure it is, and what to do

/// How much the figure can be leaned on, as bars and words, with its give or
/// take; or what's flagged about it. Under the figure on the sheet, and at the
/// top of Ask about this figure.
class BmrConfidenceLine extends StatelessWidget {
  const BmrConfidenceLine({super.key, required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final flag = b.flag;
    if (flag != null) {
      return Row(
        children: [
          const Icon(
            LucideIcons.triangleAlert,
            size: 16,
            color: TokenColors.statusWarning,
          ),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: Text(
              flag,
              style: TokenText.bodyS.copyWith(
                color: TokenColors.statusWarning,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
        ],
      );
    }
    final label = b.confidenceLabel;
    if (label == null) return const SizedBox.shrink();
    final level = switch (b.confidence) {
      BmrWorkingConfidence.firm => 3,
      BmrWorkingConfidence.early => 2,
      _ => 1,
    };
    return Wrap(
      crossAxisAlignment: WrapCrossAlignment.center,
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s4,
      children: [
        _Strength(level: level),
        Text(
          label,
          style: TokenText.bodyS.copyWith(fontWeight: FontWeight.w600),
        ),
        if (b.plusMinus != null)
          Text(
            l10n.workingGiveOrTake(_kcal(b.plusMinus)),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
      ],
    );
  }
}

/// Three bars, like a signal: one for a starting figure, two for an early
/// read, three for a firm one.
class _Strength extends StatelessWidget {
  const _Strength({required this.level});

  final int level;

  @override
  Widget build(BuildContext context) {
    return ExcludeSemantics(
      child: Row(
        mainAxisSize: MainAxisSize.min,
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          for (var i = 1; i <= 3; i++) ...[
            if (i > 1) const SizedBox(width: 2),
            Container(
              width: 4,
              height: 4.0 + 4 * i,
              decoration: BoxDecoration(
                color: i <= level
                    ? TokenColors.accentLight
                    : TokenColors.textMuted.withValues(alpha: 0.3),
                borderRadius: BorderRadius.circular(1.5),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The one thing to do about the figure, set apart by an accent edge.
class _Next extends StatelessWidget {
  const _Next(this.text);

  final String text;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      padding: const EdgeInsets.only(left: TokenSpace.s12),
      decoration: const BoxDecoration(
        border: Border(
          left: BorderSide(color: TokenColors.accentLight, width: 3),
        ),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingNext),
          const SizedBox(height: TokenSpace.s4),
          Text(text, style: TokenText.body),
        ],
      ),
    );
  }
}

/// A note on a working sheet: a tile with an info icon, or a warning one.
class WorkingNote extends StatelessWidget {
  const WorkingNote(this.text, {super.key, this.warning = false});

  final String text;
  final bool warning;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        border: Border.all(
          color: warning ? TokenColors.statusWarning : TokenColors.borderGlass,
        ),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(
            warning ? LucideIcons.triangleAlert : LucideIcons.info,
            size: 18,
            color: warning
                ? TokenColors.statusWarning
                : TokenColors.accentLight,
          ),
          const SizedBox(width: TokenSpace.s10),
          Expanded(child: Text(text, style: TokenText.bodyS)),
        ],
      ),
    );
  }
}

// ---------------------------------------------------------------------------
// The one equation

class _EquationCard extends StatelessWidget {
  const _EquationCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(
      color: TokenColors.textMuted,
      height: 1.4,
    );
    final period = b.periodFrom != null && b.periodTo != null;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(BmrEquation.heading(l10n, b)),
          const SizedBox(height: TokenSpace.s12),
          BmrEquation(b: b),
          const SizedBox(height: TokenSpace.s12),
          // The figure up top is where these days are taking it, so the sum's
          // own answer is named as these days'.
          Text(
            b.observed == null
                ? l10n.workingBmrWhat
                : l10n.workingBmrWhatTheseDays(_kcal(b.observed)),
            style: muted,
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            period
                ? l10n.workingBmrEquationData(
                    b.daysLogged ?? 0,
                    b.periodDays ?? 0,
                    (b.weighIns ?? const <BmrWeighIn>[]).length,
                    StatsFormat.change(b.weightChange, places: 2),
                  )
                : l10n.workingBmrEquationNoData,
            style: muted,
          ),
        ],
      ),
    );
  }
}

/// The one equation resting burn is solved from, as tiles: eaten − (resting +
/// active) = weight change, each a day over the days between the weigh-ins.
/// Resting and active sit together as what was burned, and resting, the one
/// that isn't measured, is the tile that stands out. Shown on the sheet and
/// at the top of Ask about this figure (FR-TRD-11).
class BmrEquation extends StatelessWidget {
  const BmrEquation({super.key, required this.b});

  final ExplanationBmr b;

  /// What the equation's numbers are: an average day over the days between
  /// the weigh-ins used.
  static String heading(AppLocalizations l10n, ExplanationBmr b) =>
      b.periodFrom != null && b.periodTo != null
      ? l10n.workingBmrEquationHeading(_day(b.periodFrom), _day(b.periodTo))
      : l10n.workingBmrEquationHeadingEmpty;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final warning = _flagged(b) && b.observed != null;
    EquationTerm term(String? value, String label, Color color) =>
        EquationTerm(value ?? '?', label, value == null ? _unknown : color);
    final eaten = term(
      b.meanIntake == null ? null : _kcal(b.meanIntake),
      l10n.workingTermEaten,
      TokenColors.entryIn,
    );
    final resting = term(
      b.observed == null ? null : _kcal(b.observed),
      l10n.workingTermResting,
      warning ? TokenColors.statusWarning : TokenColors.accentLight,
    );
    final active = term(
      b.meanActive == null ? null : _kcal(b.meanActive),
      l10n.workingTermActive,
      TokenColors.entryOut,
    );
    final change = term(
      b.impliedBalance == null
          ? null
          : StatsFormat.change(b.impliedBalance, places: 0),
      l10n.workingTermWeightChange,
      TokenColors.chartWeight,
    );
    final burned = b.observed != null && b.meanActive != null
        ? b.observed! + b.meanActive!
        : null;
    return Semantics(
      label: l10n.workingBmrEquationLabel(
        eaten.value,
        resting.value,
        active.value,
        change.value,
      ),
      excludeSemantics: true,
      child: IntrinsicHeight(
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Expanded(flex: 10, child: _TermTile(term: eaten)),
            const _Operator('−'),
            Expanded(
              flex: 24,
              child: Container(
                padding: const EdgeInsets.fromLTRB(6, 4, 6, 6),
                decoration: BoxDecoration(
                  borderRadius: BorderRadius.circular(TokenRadius.chip + 4),
                  border: Border.all(color: TokenColors.borderGlass),
                ),
                child: Column(
                  children: [
                    Text(
                      burned == null
                          ? l10n.workingTermBurned
                          : l10n.workingTermBurnedTotal(_kcal(burned)),
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s4),
                    Expanded(
                      child: Row(
                        crossAxisAlignment: CrossAxisAlignment.stretch,
                        children: [
                          Expanded(
                            child: _TermTile(
                              term: resting,
                              filled: b.observed != null,
                            ),
                          ),
                          const _Operator('+'),
                          Expanded(child: _TermTile(term: active)),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
            ),
            const _Operator('='),
            Expanded(flex: 10, child: _TermTile(term: change)),
          ],
        ),
      ),
    );
  }

  /// A term with nothing to put in it yet.
  static final _unknown = TokenColors.textMuted.withValues(alpha: 0.7);
}

/// One tile of an [EquationRow]: its value, its label and its colour.
class EquationTerm {
  const EquationTerm(this.value, this.label, this.color);

  final String value;
  final String label;
  final Color color;
}

/// An equation as tiles, such as steps + workouts = active burn.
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
    children.add(Expanded(child: _TermTile(term: result, filled: true)));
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
  const _TermTile({required this.term, this.filled = false});

  final EquationTerm term;
  final bool filled;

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

// ---------------------------------------------------------------------------
// Weight change: the weigh-ins and the line through them

typedef _Point = (DateTime, double);

/// What the weigh-ins chart draws.
class _WeighIns {
  _WeighIns._({
    required this.used,
    required this.leftOut,
    required this.filled,
    required this.smoothed,
    required this.smoothedOff,
    required this.toCheck,
    required this.line,
  });

  /// The weigh-ins the change is read from.
  final List<_Point> used;

  /// Weigh-ins left out as slips or strays.
  final List<_Point> leftOut;

  /// Weights filled in later, which aren't weigh-ins.
  final List<_Point> filled;

  /// The smoothed weight, day by day.
  final List<_Point> smoothed;

  /// Whether the smoothed weight sits away from the weigh-ins, which the sheet
  /// then points out.
  final bool smoothedOff;

  /// One of [used] that sits well off the line through the others.
  final _Point? toCheck;

  /// The change as it's read: from the weight at the first day to the last.
  final (_Point, _Point)? line;

  bool get hasPoints =>
      used.isNotEmpty || leftOut.isNotEmpty || filled.isNotEmpty;

  static _Point? _point(String? date, num? kg) =>
      date == null || kg == null ? null : (ApiDate.parse(date), kg.toDouble());

  static _WeighIns of(Explanation e) {
    final b = e.bmr!;
    final used = <_Point>[];
    final leftOut = <_Point>[];
    final known = <String>{};
    for (final w in b.weighIns ?? const <BmrWeighIn>[]) {
      final p = _point(w.date, w.kg);
      if (p == null) continue;
      used.add(p);
      known.add(w.date!);
    }
    for (final w in b.weighInsLeftOut ?? const <BmrWeighIn>[]) {
      final p = _point(w.date, w.kg);
      if (p == null) continue;
      leftOut.add(p);
      known.add(w.date!);
    }
    final filled = <_Point>[];
    final smoothed = <_Point>[];
    for (final d in e.inputs ?? const <InputDay>[]) {
      final trend = _point(d.date, d.trend);
      if (trend != null) smoothed.add(trend);
      final weight = _point(d.date, d.weighIn);
      if (weight != null && !known.contains(d.date)) filled.add(weight);
    }
    final from = _point(b.periodFrom, b.weightStart);
    final to = _point(b.periodTo, b.weightEnd);
    return _WeighIns._(
      used: used,
      leftOut: leftOut,
      filled: filled,
      smoothed: smoothed,
      smoothedOff: b.smoothedOff ?? false,
      toCheck: _point(b.weighInToCheck?.date, b.weighInToCheck?.kg),
      line: from == null || to == null ? null : (from, to),
    );
  }
}

/// The weigh-ins as dots, the change read from them as a line, and the
/// smoothed weight dashed, so it shows where the two disagree.
class _WeighInsCard extends StatelessWidget {
  const _WeighInsCard({required this.explanation});

  final Explanation explanation;

  static bool hasData(Explanation e) => _WeighIns.of(e).hasPoints;

  /// Whether there's something to see in the weigh-ins, so their picture goes
  /// above the fold: a note about them, or one the sheet asks to be checked.
  static bool upFront(Explanation e) {
    final b = e.bmr!;
    return ((b.weighInNotes ?? const <String>[]).isNotEmpty ||
            b.weighInToCheck != null) &&
        hasData(e);
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final b = explanation.bmr!;
    final data = _WeighIns.of(explanation);
    final change = b.weightChange;
    final days = b.periodDays;
    final measured = change != null && days != null && days > 0;
    final heading = measured
        ? l10n.workingWeightChangeHeading(
            StatsFormat.change(change, places: 2),
            days,
          )
        : l10n.workingWeighInsHeading;
    final fromWeighIns = b.fromWeighIns ?? true;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(heading),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            excludeSemantics: true,
            label: l10n.workingChartLabel(heading),
            child: SizedBox(
              height: 150,
              child: CustomPaint(
                size: Size.infinite,
                painter: _WeighInsPainter(data),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          _KeyRow([
            _KeyItem(
              _Mark.dot,
              TokenColors.accentLight,
              l10n.workingKeyWeighIns,
            ),
            if (data.line != null)
              _KeyItem(
                _Mark.line,
                TokenColors.chartWeight,
                fromWeighIns
                    ? l10n.workingKeyChange
                    : l10n.workingKeyChangeSmoothed,
              ),
            if (data.smoothed.length > 1)
              _KeyItem(
                _Mark.dashed,
                TokenColors.textMuted,
                l10n.workingKeySmoothed,
              ),
            if (data.leftOut.isNotEmpty)
              _KeyItem(
                _Mark.cross,
                TokenColors.statusWarning,
                l10n.workingKeyLeftOut,
              ),
            if (data.toCheck != null)
              _KeyItem(
                _Mark.ring,
                TokenColors.statusWarning,
                l10n.workingKeyToCheck,
              ),
            if (data.filled.isNotEmpty)
              _KeyItem(
                _Mark.faintDot,
                TokenColors.textMuted,
                l10n.workingKeyFilledIn,
              ),
          ]),
          if (measured && b.impliedBalance != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.workingWeightChangeCaption(
                _kcal(b.kcalPerKg),
                StatsFormat.change(change, places: 2),
                days,
                StatsFormat.change(b.impliedBalance, places: 0),
              ),
              style: TokenText.caption.copyWith(
                color: TokenColors.textMuted,
                height: 1.4,
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _WeighInsPainter extends CustomPainter {
  _WeighInsPainter(this.data);

  final _WeighIns data;

  @override
  void paint(Canvas canvas, Size size) {
    final line = data.line;
    final dates = [
      for (final p in [
        ...data.used,
        ...data.leftOut,
        ...data.filled,
        ...data.smoothed,
        if (line != null) ...[line.$1, line.$2],
      ])
        _dayNumber(p.$1),
    ];
    // The weigh-ins and the change read from them set the scale.
    final values = [
      for (final p in [
        ...data.used,
        ...data.filled,
        if (line != null) ...[line.$1, line.$2],
      ])
        p.$2,
    ];
    if (dates.isEmpty) return;
    final smoothed = [for (final p in data.smoothed) p.$2];
    final leftOut = [for (final p in data.leftOut) p.$2];
    if (values.isEmpty) values.addAll(smoothed);
    if (values.isEmpty) values.addAll(leftOut);
    final first = dates.reduce(math.min);
    final last = dates.reduce(math.max);
    final span = math.max(1, last - first);
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    // A weigh-in left out joins the scale when it's near it. A slip far off
    // would flatten everything else, so it's pinned to the edge instead. The
    // smoothed weight joins where it's near too, and runs off the edge where a
    // slip has thrown it; unless it sits away from the weigh-ins throughout,
    // which is then what the picture is there to show.
    final reach = math.max(1.5, hi - lo);
    final joining = [
      for (final v in [...leftOut, ...smoothed])
        if (v >= lo - reach && v <= hi + reach) v,
      if (data.smoothedOff) ...smoothed,
    ];
    for (final v in joining) {
      lo = math.min(lo, v);
      hi = math.max(hi, v);
    }
    if (hi - lo < 1) {
      final mid = (hi + lo) / 2;
      lo = mid - 0.5;
      hi = mid + 0.5;
    }
    final step = _niceStep((hi - lo) / 3, const [0.5, 1, 2, 5, 10, 20, 50]);
    lo = (lo / step).floor() * step;
    hi = (hi / step).ceil() * step;

    const left = 50.0;
    const right = 8.0;
    const top = 8.0;
    const bottom = 22.0;
    final w = size.width - left - right;
    final h = size.height - top - bottom;
    double x(DateTime d) => left + w * (_dayNumber(d) - first) / span;
    double y(double v) => top + h - (v - lo) / (hi - lo) * h;

    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    for (var v = lo; v <= hi + step / 100; v += step) {
      canvas.drawLine(Offset(left, y(v)), Offset(left + w, y(v)), grid);
      paintWorkingText(
        canvas,
        '${step < 1 ? StatsFormat.oneDp(v) : StatsFormat.whole(v)} kg',
        Offset(0, y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: left - 8,
      );
    }

    // The days the change is measured across.
    if (line != null) {
      canvas.drawRect(
        Rect.fromLTRB(x(line.$1.$1), top, x(line.$2.$1), top + h),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.07),
      );
    }

    if (data.smoothed.length > 1) {
      final sorted = [...data.smoothed]..sort((a, c) => a.$1.compareTo(c.$1));
      final path = Path()..moveTo(x(sorted.first.$1), y(sorted.first.$2));
      for (final p in sorted.skip(1)) {
        path.lineTo(x(p.$1), y(p.$2));
      }
      // Kept to the chart, with room for a line along its edge.
      canvas.save();
      canvas.clipRect(Rect.fromLTRB(left, top, left + w, top + h).inflate(1));
      _dashedPath(canvas, path, TokenColors.textMuted, width: 1.5);
      canvas.restore();
    }
    for (final (date, v) in data.filled) {
      canvas.drawCircle(
        Offset(x(date), y(v)),
        3,
        Paint()
          ..color = TokenColors.textMuted.withValues(alpha: 0.6)
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.2,
      );
    }
    if (line != null) {
      final a = Offset(x(line.$1.$1), y(line.$1.$2));
      final z = Offset(x(line.$2.$1), y(line.$2.$2));
      final paint = Paint()
        ..color = TokenColors.chartWeight
        ..strokeWidth = 2.5
        ..strokeCap = StrokeCap.round;
      canvas.drawLine(a, z, paint);
    }
    for (final (date, v) in data.used) {
      final at = Offset(x(date), y(v));
      canvas.drawCircle(at, 4.5, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 3.5, Paint()..color = TokenColors.accentLight);
    }
    final warning = Paint()
      ..color = TokenColors.statusWarning
      ..strokeWidth = 1.8
      ..strokeCap = StrokeCap.round
      ..style = PaintingStyle.stroke;
    if (data.toCheck case (final date, final v)) {
      canvas.drawCircle(Offset(x(date), y(v)), 8, warning);
    }
    for (final (date, v) in data.leftOut) {
      final pinned = v < lo || v > hi;
      final at = Offset(
        x(date),
        pinned ? (v > hi ? top + 5 : top + h - 5) : y(v),
      );
      canvas.drawLine(
        at + const Offset(-4, -4),
        at + const Offset(4, 4),
        warning,
      );
      canvas.drawLine(
        at + const Offset(-4, 4),
        at + const Offset(4, -4),
        warning,
      );
      if (pinned) {
        // Off the scale: say what it was beside the mark.
        final label = '${StatsFormat.weighIn(v)} kg ${v > hi ? '↑' : '↓'}';
        final onRight = at.dx < left + w * 0.6;
        paintWorkingText(
          canvas,
          label,
          Offset(onRight ? at.dx + 9 : left, at.dy - 7),
          TokenColors.statusWarning,
          alignRight: !onRight,
          width: onRight ? null : at.dx - 9 - left,
        );
      }
    }

    paintWorkingText(
      canvas,
      _dayMonth.format(DateTime.utc(1970).add(Duration(days: first))),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
    );
    paintWorkingText(
      canvas,
      _dayMonth.format(DateTime.utc(1970).add(Duration(days: last))),
      Offset(left, top + h + 6),
      TokenColors.textMuted,
      alignRight: true,
      width: w,
    );
  }

  @override
  bool shouldRepaint(_WeighInsPainter old) => old.data != data;
}

// ---------------------------------------------------------------------------
// Eaten and active: the days they're averaged over

enum _DayKind { logged, later, none, open }

/// The days eaten and active are averaged over: logged on the day, filled in
/// later, or not logged.
class _DaysCard extends StatelessWidget {
  const _DaysCard({required this.explanation});

  final Explanation explanation;

  /// The days between the weigh-ins, or for a method that reads the smoothed
  /// weight, every day it looks back over.
  static List<InputDay> days(Explanation e) {
    final b = e.bmr!;
    final inputs = e.inputs ?? const <InputDay>[];
    final weighIns = b.fromWeighIns ?? true;
    // Dates as the API sends them sort as text. Between the weigh-ins, the
    // last one's own day isn't among them; a window includes its last day.
    final from = weighIns ? b.periodFrom : e.window?.from;
    final to = weighIns ? b.periodTo : e.window?.to;
    if (from == null || to == null) return const [];
    return [
      for (final d in inputs)
        if (d.date != null &&
            d.date!.compareTo(from) >= 0 &&
            (weighIns ? d.date!.compareTo(to) < 0 : d.date!.compareTo(to) <= 0))
          d,
    ];
  }

  static _DayKind kind(InputDay d) {
    final closed =
        d.status == InputDayStatus.closed ||
        d.status == InputDayStatus.reconstructed;
    final counted = d.counted ?? false;
    if (d.status == InputDayStatus.reconstructed ||
        (!counted && closed && d.intake != null)) {
      return _DayKind.later;
    }
    if (counted) return _DayKind.logged;
    return d.status == InputDayStatus.open ? _DayKind.open : _DayKind.none;
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final b = explanation.bmr!;
    final days = _DaysCard.days(explanation);
    final kinds = [for (final d in days) kind(d)];
    int count(_DayKind kind) => kinds.where((k) => k == kind).length;
    final later = count(_DayKind.later);
    final none = count(_DayKind.none);
    final open = count(_DayKind.open);
    final muted = TokenText.caption.copyWith(
      color: TokenColors.textMuted,
      height: 1.4,
    );
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(
            l10n.workingDaysHeading(count(_DayKind.logged), days.length),
          ),
          const SizedBox(height: TokenSpace.s10),
          ExcludeSemantics(
            child: _DaySquares(days: days, kinds: kinds),
          ),
          const SizedBox(height: TokenSpace.s8),
          // The key counts each kind, so no sentence has to.
          _KeyRow([
            _KeyItem(
              _Mark.square,
              TokenColors.entryIn,
              l10n.workingKeyLogged(count(_DayKind.logged)),
            ),
            if (later > 0)
              _KeyItem(
                _Mark.dashedSquare,
                TokenColors.textMuted,
                (b.fromWeighIns ?? true)
                    ? l10n.workingKeyLaterNotCounted(later)
                    : l10n.workingKeyLater(later),
              ),
            if (none > 0)
              _KeyItem(
                _Mark.faintSquare,
                TokenColors.textMuted,
                l10n.workingKeyNotLogged(none),
              ),
            if (open > 0)
              _KeyItem(
                _Mark.faintSquare,
                TokenColors.textMuted,
                l10n.workingKeyOpen(open),
              ),
          ]),
          if (b.meanIntake != null && b.meanActive != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.workingDaysCaption(_kcal(b.meanIntake), _kcal(b.meanActive)),
              style: muted,
            ),
          ],
          for (final note in b.dayNotes ?? const <String>[]) ...[
            const SizedBox(height: TokenSpace.s4),
            Text(note, style: muted),
          ],
        ],
      ),
    );
  }
}

class _DaySquares extends StatelessWidget {
  const _DaySquares({required this.days, required this.kinds});

  final List<InputDay> days;
  final List<_DayKind> kinds;

  @override
  Widget build(BuildContext context) {
    final weekday = DateFormat('E', 'en_AU');
    final compact = days.length > 10;
    final squares = [
      for (var i = 0; i < days.length; i++)
        _DaySquare(
          kind: kinds[i],
          label: compact || days[i].date == null
              ? ''
              : weekday.format(ApiDate.parse(days[i].date!)).substring(0, 1),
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
        for (final s in squares) SizedBox(width: 18, height: 18, child: s),
      ],
    );
  }
}

class _DaySquare extends StatelessWidget {
  const _DaySquare({required this.kind, required this.label});

  final _DayKind kind;
  final String label;

  @override
  Widget build(BuildContext context) {
    final logged = kind == _DayKind.logged;
    return CustomPaint(
      painter: logged
          ? null
          : _DashedBorderPainter(
              color: kind == _DayKind.later
                  ? TokenColors.textMuted
                  : TokenColors.textMuted.withValues(alpha: 0.35),
              radius: label.isEmpty ? 5 : 8,
            ),
      child: Container(
        height: label.isEmpty ? 18 : 30,
        decoration: BoxDecoration(
          color: logged ? TokenColors.entryIn.withValues(alpha: 0.3) : null,
          borderRadius: BorderRadius.circular(label.isEmpty ? 5 : 8),
        ),
        alignment: Alignment.center,
        child: Text(
          label,
          style: TokenText.caption.copyWith(
            color: kind == _DayKind.none || kind == _DayKind.open
                ? TokenColors.textMuted.withValues(alpha: 0.6)
                : TokenColors.textMuted,
          ),
        ),
      ),
    );
  }
}

class _DashedBorderPainter extends CustomPainter {
  _DashedBorderPainter({required this.color, required this.radius});

  final Color color;
  final double radius;

  @override
  void paint(Canvas canvas, Size size) {
    _dashedPath(
      canvas,
      Path()..addRRect(
        RRect.fromRectAndRadius(
          (Offset.zero & size).deflate(0.75),
          Radius.circular(radius),
        ),
      ),
      color,
      width: 1.5,
      dash: 3,
      gap: 3,
    );
  }

  @override
  bool shouldRepaint(_DashedBorderPainter old) =>
      old.color != color || old.radius != radius;
}

// ---------------------------------------------------------------------------
// Resting: what these days say, and where that leaves the figure

class _ScaleRow {
  const _ScaleRow(
    this.label,
    this.value,
    this.margin,
    this.color, {
    this.strong = false,
  });

  final String label;
  final double value;

  /// How far out it may be either way, or null where that isn't worked out.
  final double? margin;
  final Color color;
  final bool strong;
}

/// The figure the day before, what these days say and the figure now, each
/// with its give or take, on one scale.
class _ScaleCard extends StatelessWidget {
  const _ScaleCard({required this.b});

  final ExplanationBmr b;

  static bool hasData(ExplanationBmr b) =>
      b.estimate != null || b.observed != null;

  static List<_ScaleRow> _rows(AppLocalizations l10n, ExplanationBmr b) {
    final observed = b.observed?.toDouble();
    final estimate = b.estimate?.toDouble();
    final used = b.observedUsed?.toDouble();
    final raw = b.raw?.toDouble();
    return [
      if (b.previous != null && observed != null)
        _ScaleRow(
          l10n.workingScaleBefore,
          b.previous!.toDouble(),
          b.previousPlusMinus?.toDouble(),
          TokenColors.textMuted,
        ),
      if (observed != null)
        _ScaleRow(
          l10n.workingScaleTheseDays,
          observed,
          b.observedPlusMinus?.toDouble(),
          _flagged(b) ? TokenColors.statusWarning : TokenColors.accentLight,
        ),
      // The earlier method's two extra steps.
      if (observed != null && used != null && (used - observed).abs() >= 1)
        _ScaleRow(l10n.workingScaleHeld, used, null, TokenColors.accentLight),
      if (raw != null && (raw - (used ?? observed ?? raw)).abs() >= 1)
        _ScaleRow(l10n.workingScaleMixed, raw, null, TokenColors.accentLight),
      if (estimate != null)
        _ScaleRow(
          l10n.workingScaleFigure,
          estimate,
          b.plusMinus?.toDouble(),
          TokenColors.textPrimary,
          strong: true,
        ),
    ];
  }

  String _text(AppLocalizations l10n, _ScaleRow row) => row.margin == null
      ? _kcal(row.value)
      : l10n.workingGiveOrTakeValue(_kcal(row.value), _kcal(row.margin));

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rows = _rows(l10n, b);
    final muted = TokenText.caption.copyWith(
      color: TokenColors.textMuted,
      height: 1.4,
    );
    final moved = b.moved;
    final showMoved =
        (b.fromWeighIns ?? true) &&
        moved != null &&
        b.previous != null &&
        b.observed != null &&
        b.estimate != null;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(
            b.observed == null
                ? l10n.workingScaleHeadingFigure
                : l10n.workingScaleHeading,
          ),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            excludeSemantics: true,
            label: [for (final row in rows) '${row.label}: ${_text(l10n, row)}']
                .join('. '),
            child: SizedBox(
              height: rows.length * _ScalePainter.rowH + _ScalePainter.axisH,
              child: CustomPaint(
                size: Size.infinite,
                painter: _ScalePainter(
                  rows: rows,
                  texts: [for (final row in rows) _text(l10n, row)],
                  bandLow: b.bandLow?.toDouble(),
                  bandHigh: b.bandHigh?.toDouble(),
                  start: b.prior?.toDouble(),
                ),
              ),
            ),
          ),
          if (b.bandLow != null || b.prior != null) ...[
            const SizedBox(height: TokenSpace.s8),
            _KeyRow([
              if (b.bandLow != null && b.bandHigh != null)
                _KeyItem(
                  _Mark.band,
                  TokenColors.accentLight,
                  l10n.workingKeyExpected(_kcal(b.bandLow), _kcal(b.bandHigh)),
                ),
              if (b.prior != null)
                _KeyItem(
                  _Mark.dotted,
                  TokenColors.textMuted,
                  l10n.workingKeyStart(_kcal(b.prior)),
                ),
            ]),
          ],
          if (showMoved) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              moved < 0.01
                  ? l10n.workingScaleMovedLittle
                  : l10n.workingScaleMoved(StatsFormat.percent(moved)),
              style: muted,
            ),
          ],
          if (b.marginNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: muted),
          ],
        ],
      ),
    );
  }
}

class _ScalePainter extends CustomPainter {
  _ScalePainter({
    required this.rows,
    required this.texts,
    required this.bandLow,
    required this.bandHigh,
    required this.start,
  });

  final List<_ScaleRow> rows;
  final List<String> texts;
  final double? bandLow;
  final double? bandHigh;
  final double? start;

  static const rowH = 46.0;
  static const axisH = 18.0;

  @override
  void paint(Canvas canvas, Size size) {
    if (rows.isEmpty) return;
    final ends = [
      for (final r in rows) ...[
        r.value - (r.margin ?? 0),
        r.value + (r.margin ?? 0),
      ],
      ?bandLow,
      ?bandHigh,
      ?start,
    ];
    var lo = ends.reduce(math.min);
    var hi = ends.reduce(math.max);
    if (hi - lo < 200) {
      final mid = (hi + lo) / 2;
      lo = mid - 100;
      hi = mid + 100;
    }
    final pad = (hi - lo) * 0.04;
    lo -= pad;
    hi += pad;
    const x0 = 6.0;
    final x1 = size.width - 6;
    double x(double v) => x0 + (v - lo) / (hi - lo) * (x1 - x0);
    final bottom = rows.length * rowH;

    if (bandLow != null && bandHigh != null) {
      canvas.drawRect(
        Rect.fromLTRB(x(bandLow!), 18, x(bandHigh!), bottom),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.08),
      );
    }
    if (start != null) {
      paintDashedLine(
        canvas,
        Offset(x(start!), 18),
        Offset(x(start!), bottom),
        TokenColors.textMuted,
        dash: 1.5,
        gap: 3.5,
      );
    }

    for (var i = 0; i < rows.length; i++) {
      final row = rows[i];
      final y = i * rowH;
      paintWorkingText(
        canvas,
        row.label,
        Offset(x0, y),
        row.strong ? TokenColors.textPrimary : TokenColors.textMuted,
        bold: row.strong,
      );
      paintWorkingText(
        canvas,
        texts[i],
        Offset(x0, y),
        row.strong ? TokenColors.textPrimary : TokenColors.textMuted,
        bold: row.strong,
        alignRight: true,
        width: x1 - x0,
      );
      final trackY = y + 31;
      canvas.drawLine(
        Offset(x0, trackY),
        Offset(x1, trackY),
        Paint()
          ..color = TokenColors.surfaceTrack
          ..strokeWidth = 4
          ..strokeCap = StrokeCap.round,
      );
      if (row.margin != null && row.margin! > 0) {
        canvas.drawRRect(
          RRect.fromLTRBR(
            x(row.value - row.margin!),
            trackY - 5,
            x(row.value + row.margin!),
            trackY + 5,
            const Radius.circular(5),
          ),
          Paint()..color = row.color.withValues(alpha: 0.3),
        );
      }
      final at = Offset(x(row.value), trackY);
      canvas.drawCircle(at, 7, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 5.5, Paint()..color = row.color);
    }

    final step = _niceStep((hi - lo) / 4, const [
      50,
      100,
      200,
      250,
      500,
      1000,
      2000,
      5000,
    ]);
    for (var v = (lo / step).ceil() * step; v <= hi; v += step) {
      final painter = TextPainter(
        text: TextSpan(
          text: _kcal(v),
          style: TokenText.caption.copyWith(
            color: TokenColors.textMuted,
            fontFeatures: const [FontFeature.tabularFigures()],
          ),
        ),
        textDirection: TextDirection.ltr,
      )..layout();
      final dx = (x(v) - painter.width / 2)
          .clamp(0.0, math.max(0.0, size.width - painter.width))
          .toDouble();
      painter.paint(canvas, Offset(dx, bottom + 4));
    }
  }

  @override
  bool shouldRepaint(_ScalePainter old) =>
      old.rows != rows || old.bandLow != bandLow || old.start != start;
}

// ---------------------------------------------------------------------------
// The last 4 weeks

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final days = b.history ?? const <BmrHistoryDay>[];
    final margins = days.any((d) => d.plusMinus != null);
    final flagged = days.any((d) => d.held ?? false);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingHistoryRestingHeading),
          const SizedBox(height: TokenSpace.s10),
          Semantics(
            excludeSemantics: true,
            label: l10n.workingChartLabel(l10n.workingHistoryRestingHeading),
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
          const SizedBox(height: TokenSpace.s8),
          _KeyRow([
            _KeyItem(
              _Mark.line,
              TokenColors.chartWeight,
              l10n.workingKeyFigure,
            ),
            if (margins)
              _KeyItem(
                _Mark.band,
                TokenColors.accentLight,
                l10n.workingKeyMargin,
              ),
            if (flagged)
              _KeyItem(
                _Mark.dot,
                TokenColors.statusWarning,
                margins ? l10n.workingKeyFarOut : l10n.workingKeyHeld,
              ),
          ]),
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
    final days = [
      for (final d in b.history ?? const <BmrHistoryDay>[])
        if (d.date != null && d.estimate != null) d,
    ];
    if (days.length < 2) return;
    final first = _dayNumber(ApiDate.parse(days.first.date!));
    final last = _dayNumber(ApiDate.parse(days.last.date!));
    final span = math.max(1, last - first);
    final start = b.prior?.toDouble();
    final values = [
      for (final d in days) ...[
        d.estimate! - (d.plusMinus ?? 0),
        d.estimate! + (d.plusMinus ?? 0),
      ],
    ];
    var lo = values.reduce(math.min).toDouble();
    var hi = values.reduce(math.max).toDouble();
    // The starting figure joins the scale when it's near the line.
    final reach = math.max(300.0, hi - lo);
    if (start != null && start >= lo - reach && start <= hi + reach) {
      lo = math.min(lo, start);
      hi = math.max(hi, start);
    }
    final step = _niceStep((hi - lo + 100) / 4, const [
      50,
      100,
      200,
      250,
      500,
      1000,
      2000,
    ]);
    lo = ((lo - step / 4) / step).floor() * step;
    hi = ((hi + step / 4) / step).ceil() * step;

    const left = 44.0;
    const top = 8.0;
    const bottom = 20.0;
    final w = size.width - left - 4;
    final h = size.height - top - bottom;
    double x(BmrHistoryDay d) =>
        left + w * (_dayNumber(ApiDate.parse(d.date!)) - first) / span;
    double y(num v) => top + h - (v - lo) / (hi - lo) * h;

    final grid = Paint()..color = TokenColors.chartGrid;
    for (var v = lo; v <= hi + 0.1; v += step) {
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
    if (start != null && start >= lo && start <= hi) {
      paintDashedLine(
        canvas,
        Offset(left, y(start)),
        Offset(left + w, y(start)),
        TokenColors.chartReference,
        dash: 3,
        gap: 5,
      );
      if (startLabel != null) {
        paintWorkingText(
          canvas,
          startLabel!,
          Offset(left, y(start) - 16),
          TokenColors.textMuted,
          small: true,
          alignRight: true,
          width: w,
        );
      }
    }

    // The give or take, as a band either side of the line.
    if (days.every((d) => d.plusMinus != null)) {
      final band = Path()
        ..moveTo(
          x(days.first),
          y(days.first.estimate! + days.first.plusMinus!),
        );
      for (final d in days.skip(1)) {
        band.lineTo(x(d), y(d.estimate! + d.plusMinus!));
      }
      for (final d in days.reversed) {
        band.lineTo(x(d), y(d.estimate! - d.plusMinus!));
      }
      band.close();
      canvas.drawPath(
        band,
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.14),
      );
    }

    final line = Path()..moveTo(x(days.first), y(days.first.estimate!));
    for (final d in days.skip(1)) {
      line.lineTo(x(d), y(d.estimate!));
    }
    canvas.drawPath(
      line,
      Paint()
        ..color = TokenColors.chartWeight
        ..strokeWidth = 2.5
        ..style = PaintingStyle.stroke
        ..strokeJoin = StrokeJoin.round,
    );
    for (final d in days) {
      if (!(d.held ?? false)) continue;
      final at = Offset(x(d), y(d.estimate!));
      canvas.drawCircle(at, 4, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 3, Paint()..color = TokenColors.statusWarning);
    }
    final end = Offset(x(days.last), y(days.last.estimate!));
    if (!(days.last.held ?? false)) {
      canvas.drawCircle(end, 5, Paint()..color = TokenColors.chartWeight);
    }

    paintWorkingText(
      canvas,
      _day(days.first.date),
      Offset(left, top + h + 4),
      TokenColors.textMuted,
      small: true,
    );
    paintWorkingText(
      canvas,
      _day(days.last.date),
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
// Keys

enum _Mark {
  dot,
  faintDot,
  ring,
  cross,
  line,
  dashed,
  dotted,
  band,
  square,
  dashedSquare,
  faintSquare,
}

/// A chart's key: each mark with what it stands for.
class _KeyRow extends StatelessWidget {
  const _KeyRow(this.items);

  final List<_KeyItem> items;

  @override
  Widget build(BuildContext context) {
    return Wrap(
      spacing: TokenSpace.s12,
      runSpacing: TokenSpace.s4,
      children: items,
    );
  }
}

class _KeyItem extends StatelessWidget {
  const _KeyItem(this.mark, this.color, this.label);

  final _Mark mark;
  final Color color;
  final String label;

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      children: [
        SizedBox(
          width: 14,
          height: 12,
          child: CustomPaint(painter: _MarkPainter(mark, color)),
        ),
        const SizedBox(width: 6),
        Flexible(
          child: Text(
            label,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ),
      ],
    );
  }
}

class _MarkPainter extends CustomPainter {
  _MarkPainter(this.mark, this.color);

  final _Mark mark;
  final Color color;

  @override
  void paint(Canvas canvas, Size size) {
    final c = size.center(Offset.zero);
    final stroke = Paint()
      ..color = color
      ..strokeWidth = 1.6
      ..strokeCap = StrokeCap.round
      ..style = PaintingStyle.stroke;
    final square = RRect.fromRectAndRadius(
      Rect.fromCenter(center: c, width: 11, height: 11),
      const Radius.circular(3),
    );
    switch (mark) {
      case _Mark.dot:
        canvas.drawCircle(c, 3.5, Paint()..color = color);
      case _Mark.faintDot:
        canvas.drawCircle(
          c,
          3,
          stroke
            ..color = color.withValues(alpha: 0.6)
            ..strokeWidth = 1.2,
        );
      case _Mark.ring:
        canvas.drawCircle(c, 5, stroke);
      case _Mark.cross:
        canvas.drawLine(
          c + const Offset(-4, -4),
          c + const Offset(4, 4),
          stroke,
        );
        canvas.drawLine(
          c + const Offset(-4, 4),
          c + const Offset(4, -4),
          stroke,
        );
      case _Mark.line:
        canvas.drawLine(
          Offset(0, c.dy),
          Offset(size.width, c.dy),
          stroke..strokeWidth = 2.5,
        );
      case _Mark.dashed:
        paintDashedLine(
          canvas,
          Offset(0, c.dy),
          Offset(size.width, c.dy),
          color,
          dash: 4,
          gap: 3,
          width: 1.5,
        );
      case _Mark.dotted:
        paintDashedLine(
          canvas,
          Offset(c.dx, 0),
          Offset(c.dx, size.height),
          color,
          dash: 1.5,
          gap: 3,
        );
      case _Mark.band:
        canvas.drawRRect(
          RRect.fromRectAndRadius(Offset.zero & size, const Radius.circular(3)),
          Paint()..color = color.withValues(alpha: 0.22),
        );
      case _Mark.square:
        canvas.drawRRect(square, Paint()..color = color.withValues(alpha: 0.3));
      case _Mark.dashedSquare:
        _dashedPath(
          canvas,
          Path()..addRRect(square),
          color,
          width: 1.5,
          dash: 3,
          gap: 3,
        );
      case _Mark.faintSquare:
        _dashedPath(
          canvas,
          Path()..addRRect(square),
          color.withValues(alpha: 0.35),
          width: 1.5,
          dash: 3,
          gap: 3,
        );
    }
  }

  @override
  bool shouldRepaint(_MarkPainter old) =>
      old.mark != mark || old.color != color;
}

// ---------------------------------------------------------------------------
// Drawing helpers

/// The smallest of [steps] that's at least [raw]: a round gap between a
/// chart's grid lines.
double _niceStep(double raw, List<double> steps) =>
    steps.firstWhere((s) => s >= raw, orElse: () => steps.last);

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
  double width = 1,
}) {
  final paint = Paint()
    ..color = color
    ..strokeWidth = width;
  final total = (b - a).distance;
  if (total == 0) return;
  final dir = (b - a) / total;
  for (var d = 0.0; d < total; d += dash + gap) {
    canvas.drawLine(a + dir * d, a + dir * math.min(total, d + dash), paint);
  }
}

void _dashedPath(
  Canvas canvas,
  Path path,
  Color color, {
  double width = 1.5,
  double dash = 4,
  double gap = 4,
}) {
  final paint = Paint()
    ..color = color
    ..strokeWidth = width
    ..style = PaintingStyle.stroke;
  for (final metric in path.computeMetrics()) {
    for (var d = 0.0; d < metric.length; d += dash + gap) {
      canvas.drawPath(
        metric.extractPath(d, math.min(metric.length, d + dash)),
        paint,
      );
    }
  }
}
