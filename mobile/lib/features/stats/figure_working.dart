import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'bmr_working.dart';
import 'stats_format.dart';

/// A figure's working as pictures (FR-TRD-06), for every figure but resting
/// burn: its equation, how its parts compare, and its last four weeks with the
/// days logged and the days it can't be trusted.
class FigureWorkingView extends StatelessWidget {
  const FigureWorkingView({
    super.key,
    required this.explanation,
    required this.picture,
  });

  final Explanation explanation;
  final ExplanationPicture picture;

  @override
  Widget build(BuildContext context) {
    final history = picture.history ?? const <HistoryDay>[];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        _EquationCard(picture: picture, figure: explanation.figure ?? ''),
        if (history.where((d) => d.value != null).length > 1) ...[
          const SizedBox(height: TokenLayout.cardGap),
          _HistoryCard(
            picture: picture,
            figure: explanation.figure ?? '',
            unit: explanation.unit,
          ),
        ],
      ],
    );
  }
}

/// The colour a term is drawn in, by what it is.
Color termColor(String? role) => switch (role) {
  'eaten' || 'meal' => TokenColors.entryIn,
  'resting' => TokenColors.chartBmr,
  'active' || 'steps' || 'workouts' || 'other' => TokenColors.entryOut,
  'weight' => TokenColors.chartWeight,
  'count' => TokenColors.textMuted,
  _ => TokenColors.accentLight,
};

String _value(Term term) {
  final v = term.value;
  if (v == null) return StatsFormat.missing;
  if (term.unit == 'kcal' || term.unit == null) return StatsFormat.whole(v);
  return StatsFormat.inUnit(v, term.unit);
}

bool _isBalance(String figure) =>
    figure == 'energy.balance' || figure == 'energy.balanceSmoothed';

class _EquationCard extends StatelessWidget {
  const _EquationCard({required this.picture, required this.figure});

  final ExplanationPicture picture;
  final String figure;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final terms = picture.terms ?? const <Term>[];
    final result = picture.result;
    final untrusted = picture.untrusted;
    final tiles = terms.length <= 3 && result != null;
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingSumTitle),
          const SizedBox(height: TokenSpace.s12),
          if (tiles)
            EquationRow(
              terms: [
                for (final t in terms)
                  EquationTerm(_value(t), t.label ?? '', termColor(t.role)),
              ],
              operators: [for (final t in terms.skip(1)) t.op ?? '+'],
              result: EquationTerm(
                _value(result),
                result.label ?? '',
                untrusted == null
                    ? termColor(result.role)
                    : TokenColors.statusWarning,
              ),
              warning: untrusted != null,
            )
          else
            _EquationList(terms: terms, result: result, warning: untrusted),
          if (_bar(terms) case final bar?) ...[
            const SizedBox(height: TokenSpace.s14),
            bar,
          ],
          if (untrusted != null) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(
              untrusted,
              style: TokenText.caption.copyWith(
                color: TokenColors.statusWarning,
              ),
            ),
          ],
        ],
      ),
    );
  }

  /// How the parts compare: what was eaten against what was burnt for a
  /// balance, and each part's share of the whole where they add up.
  Widget? _bar(List<Term> terms) {
    final values = [for (final t in terms) (t.value ?? 0).toDouble()];
    if (terms.length < 2 || values.any((v) => v < 0)) return null;
    if (figure == 'energy.balance') {
      return _SplitBar(
        rows: [
          [(values[0], termColor(terms[0].role))],
          [
            for (final (i, t) in terms.indexed.skip(1))
              (values[i], termColor(t.role)),
          ],
        ],
      );
    }
    if (terms.every((t) => t.op == null || t.op == '+')) {
      return _SplitBar(
        rows: [
          [
            for (final (i, t) in terms.indexed)
              (values[i], termColor(t.role).withValues(alpha: 1 - 0.2 * i)),
          ],
        ],
      );
    }
    return null;
  }
}

/// More terms than fit as tiles, such as a day's meals: one row each, then
/// what they come to.
class _EquationList extends StatelessWidget {
  const _EquationList({
    required this.terms,
    required this.result,
    required this.warning,
  });

  final List<Term> terms;
  final Term? result;
  final String? warning;

  @override
  Widget build(BuildContext context) {
    Widget row(Term t, {String sign = '', bool total = false}) => Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
      child: Row(
        children: [
          SizedBox(
            width: 18,
            child: Text(
              sign,
              style: TokenText.body.copyWith(color: TokenColors.textMuted),
            ),
          ),
          Container(
            width: 10,
            height: 10,
            decoration: BoxDecoration(
              color: termColor(t.role),
              shape: BoxShape.circle,
            ),
          ),
          const SizedBox(width: TokenSpace.s8),
          Expanded(
            child: Text(
              t.label ?? '',
              style: total
                  ? TokenText.body.copyWith(fontWeight: FontWeight.w700)
                  : TokenText.body,
            ),
          ),
          Text(
            '${_value(t)} ${t.unit ?? ''}'.trim(),
            style: (total ? TokenText.title : TokenText.body).copyWith(
              color: total && warning != null
                  ? TokenColors.statusWarning
                  : termColor(t.role),
            ),
          ),
        ],
      ),
    );
    return Column(
      children: [
        for (final (i, t) in terms.indexed)
          row(t, sign: i == 0 ? '' : t.op ?? '+'),
        if (result != null) ...[
          const Divider(height: TokenSpace.s12, color: TokenColors.chartGrid),
          row(result!, sign: '=', total: true),
        ],
      ],
    );
  }
}

/// Bars of coloured segments on one scale, so their lengths compare.
class _SplitBar extends StatelessWidget {
  const _SplitBar({required this.rows});

  final List<List<(double, Color)>> rows;

  @override
  Widget build(BuildContext context) {
    final total = rows
        .map((r) => r.fold<double>(0, (sum, s) => sum + s.$1))
        .fold<double>(0, math.max);
    if (total <= 0) return const SizedBox.shrink();
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        return Column(
          children: [
            for (final row in rows)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 3),
                child: Row(
                  children: [
                    for (final (value, color) in row)
                      if (value > 0)
                        Container(
                          width: math.max(2, width * value / total - 2),
                          height: 12,
                          margin: const EdgeInsets.only(right: 2),
                          decoration: BoxDecoration(
                            color: color,
                            borderRadius: BorderRadius.circular(4),
                          ),
                        ),
                  ],
                ),
              ),
          ],
        );
      },
    );
  }
}

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({
    required this.picture,
    required this.figure,
    required this.unit,
  });

  final ExplanationPicture picture;
  final String figure;
  final String? unit;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = picture.history ?? const <HistoryDay>[];
    final weight = unit != 'kcal';
    final logged = picture.daysLogged ?? 0;
    final flagged = history.where((d) => d.flagged == true).length;
    final caption = [
      weight
          ? l10n.workingHistoryWeighed(logged, history.length)
          : l10n.workingHistoryLogged(logged, history.length),
      if (flagged > 0) l10n.workingHistoryFlagged(flagged),
    ].join(' ');
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.workingHistoryHeading),
          const SizedBox(height: TokenSpace.s8),
          Semantics(
            excludeSemantics: true,
            label: l10n.workingChartLabel(caption),
            child: SizedBox(
              height: 140,
              child: CustomPaint(
                size: Size.infinite,
                painter: _HistoryPainter(
                  days: history,
                  line: weight,
                  signed: _isBalance(figure),
                ),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            caption,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

/// The last four weeks: bars for an energy figure (above and below zero for a
/// balance), a line for a smoothed measurement. A day not logged has a hollow
/// dot under it, and a day that can't be trusted is drawn in the warning
/// colour.
class _HistoryPainter extends CustomPainter {
  _HistoryPainter({
    required this.days,
    required this.line,
    required this.signed,
  });

  final List<HistoryDay> days;
  final bool line;
  final bool signed;

  static const _labelWidth = 44.0;
  static const _dotRow = 10.0;

  @override
  void paint(Canvas canvas, Size size) {
    if (days.isEmpty) return;
    final chart = Rect.fromLTRB(
      0,
      6,
      size.width - _labelWidth,
      size.height - _dotRow - 4,
    );
    final (lo, hi, pad) = _range();
    double y(double v) => chart.bottom - (v - lo) / (hi - lo) * chart.height;
    final step = chart.width / days.length;
    double x(int i) => chart.left + step * (i + 0.5);

    final zero = line ? null : y(0);
    _paintFrame(canvas, chart, zero);
    if (line) {
      _paintLine(canvas, x, y);
    } else {
      _paintBars(canvas, x, y, step, zero!);
    }
    _paintLogged(canvas, size, x);

    String label(double v) =>
        line ? StatsFormat.oneDp(v) : StatsFormat.whole(v);
    paintWorkingText(
      canvas,
      label(hi - pad),
      Offset(chart.right + 6, y(hi - pad) - 7),
      TokenColors.textMuted,
      small: true,
    );
    paintWorkingText(
      canvas,
      label(lo + pad),
      Offset(chart.right + 6, y(lo + pad) - 7),
      TokenColors.textMuted,
      small: true,
    );
  }

  /// The scale's bottom and top, with the room added round a line.
  (double, double, double) _range() {
    final values = [
      for (final d in days)
        if (d.value != null) d.value!.toDouble(),
    ];
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    if (!line) {
      lo = math.min(lo, 0);
      hi = math.max(hi, 0);
    }
    if (hi - lo < 1e-6) {
      hi += 1;
      lo -= line ? 1 : 0;
    }
    final pad = line ? (hi - lo) * 0.15 : 0.0;
    return (lo - pad, hi + pad, pad);
  }

  /// Lines along the top and bottom, and zero for bars.
  void _paintFrame(Canvas canvas, Rect chart, double? zero) {
    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    canvas.drawLine(
      Offset(chart.left, chart.top),
      Offset(chart.right, chart.top),
      grid,
    );
    canvas.drawLine(
      Offset(chart.left, chart.bottom),
      Offset(chart.right, chart.bottom),
      grid,
    );
    if (zero != null) {
      canvas.drawLine(
        Offset(chart.left, zero),
        Offset(chart.right, zero),
        Paint()
          ..color = TokenColors.chartReference
          ..strokeWidth = 1,
      );
    }
  }

  void _paintLine(
    Canvas canvas,
    double Function(int) x,
    double Function(double) y,
  ) {
    final path = Path();
    var started = false;
    for (final (i, d) in days.indexed) {
      if (d.value == null) continue;
      final p = Offset(x(i), y(d.value!.toDouble()));
      started ? path.lineTo(p.dx, p.dy) : path.moveTo(p.dx, p.dy);
      started = true;
    }
    canvas.drawPath(
      path,
      Paint()
        ..color = TokenColors.chartWeight
        ..style = PaintingStyle.stroke
        ..strokeWidth = 2,
    );
  }

  void _paintBars(
    Canvas canvas,
    double Function(int) x,
    double Function(double) y,
    double step,
    double zero,
  ) {
    for (final (i, d) in days.indexed) {
      if (d.value == null) continue;
      final v = d.value!.toDouble();
      final top = math.min(y(v), zero);
      final bottom = math.max(y(v), zero);
      canvas.drawRRect(
        RRect.fromRectAndRadius(
          Rect.fromLTRB(
            x(i) - step * 0.32,
            top,
            x(i) + step * 0.32,
            math.max(bottom, top + 1),
          ),
          const Radius.circular(2),
        ),
        Paint()
          ..color = _barColor(
            d,
            v,
          ).withValues(alpha: d.logged == true ? 0.9 : 0.4),
      );
    }
  }

  Color _barColor(HistoryDay d, double v) {
    if (d.flagged == true) return TokenColors.statusWarning;
    if (!signed) return TokenColors.accentLight;
    return v <= 0 ? TokenColors.statusGood : TokenColors.entryIn;
  }

  /// Days logged, as dots under the chart.
  void _paintLogged(Canvas canvas, Size size, double Function(int) x) {
    for (final (i, d) in days.indexed) {
      final c = Offset(x(i), size.height - _dotRow / 2);
      canvas.drawCircle(
        c,
        2.5,
        Paint()
          ..color = d.logged == true
              ? TokenColors.textMuted
              : TokenColors.chartReference
          ..style = d.logged == true ? PaintingStyle.fill : PaintingStyle.stroke
          ..strokeWidth = 1,
      );
    }
  }

  @override
  bool shouldRepaint(_HistoryPainter old) => old.days != days;
}
