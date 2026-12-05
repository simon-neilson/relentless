part of 'bmr_working.dart';

// Resting burn's working: the figure over the last weeks.

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.b});

  final ExplanationBmr b;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final days = b.history ?? const <BmrHistoryDay>[];
    final gives = days.any((d) => d.plusMinus != null);
    final doubted = days.any((d) => d.held ?? false);
    final heading = b.historyTitle ?? '';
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
              height: 170,
              child: CustomPaint(
                size: Size.infinite,
                painter: _HistoryPainter(b: b),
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
            if (gives)
              _KeyItem(
                _Mark.band,
                TokenColors.accentLight,
                l10n.workingKeyMargin,
              ),
            if (_HistoryPainter.startShown(b))
              _KeyItem(
                _Mark.dashed,
                TokenColors.chartReference,
                // Named as the top of the sheet names it, never by two names.
                (b.priorFromProfile ?? true)
                    ? l10n.workingKeyUsual(_kcal(b.prior))
                    : l10n.workingKeyStartSet(_kcal(b.prior)),
              ),
            if (doubted)
              _KeyItem(
                _Mark.dot,
                TokenColors.statusWarning,
                (b.fromWeighIns ?? true)
                    ? l10n.workingKeyFarOut
                    : l10n.workingKeyHeld,
              ),
          ]),
          // What the line is, where it shows the figure leaving what it started
          // from: the estimate settling, not a body that changed in a fortnight.
          if (b.historyNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _HistoryPainter extends CustomPainter {
  _HistoryPainter({required this.b});

  final ExplanationBmr b;

  static List<BmrHistoryDay> _days(ExplanationBmr b) => [
    for (final d in b.history ?? const <BmrHistoryDay>[])
      if (d.date != null && d.estimate != null) d,
  ];

  /// The figure's range over the days, give or take included.
  static (double, double)? _range(ExplanationBmr b) {
    final values = [
      for (final d in _days(b)) ...[
        d.estimate! - (d.plusMinus ?? 0),
        d.estimate! + (d.plusMinus ?? 0),
      ],
    ];
    if (values.isEmpty) return null;
    return (
      values.reduce(math.min).toDouble(),
      values.reduce(math.max).toDouble(),
    );
  }

  /// Whether the starting figure is drawn with the line: near enough to share
  /// its scale, and not under the line itself all the way along.
  static bool startShown(ExplanationBmr b) {
    final start = b.prior?.toDouble();
    final range = _range(b);
    if (start == null || range == null) return false;
    if (_days(b).every((d) => (d.estimate! - start).abs() < 10)) return false;
    final reach = math.max(300.0, range.$2 - range.$1);
    return start >= range.$1 - reach && start <= range.$2 + reach;
  }

  static const _left = 44.0;
  static const _right = 10.0;
  static const _top = 8.0;
  static const _bottom = 20.0;

  @override
  void paint(Canvas canvas, Size size) {
    final days = _days(b);
    final range = _range(b);
    if (days.length < 2 || range == null) return;
    final start = startShown(b) ? b.prior!.toDouble() : null;
    final s = _scale(size, days, range, start);
    _paintGrid(canvas, s, start);
    _paintBands(canvas, s, days);
    _paintLine(canvas, s, days);
    paintWorkingText(
      canvas,
      _day(days.first.date),
      Offset(_left, _top + s.h + 4),
      TokenColors.textMuted,
      small: true,
    );
    paintWorkingText(
      canvas,
      _day(days.last.date),
      Offset(_left, _top + s.h + 4),
      TokenColors.textMuted,
      small: true,
      alignRight: true,
      width: s.w,
    );
  }

  static _HistoryScale _scale(
    Size size,
    List<BmrHistoryDay> days,
    (double, double) range,
    double? start,
  ) {
    final first = _dayNumber(ApiDate.parse(days.first.date!));
    final last = _dayNumber(ApiDate.parse(days.last.date!));
    var (lo, hi) = range;
    if (start != null) {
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
    return _HistoryScale(
      first: first,
      span: math.max(1, last - first),
      lo: ((lo - step / 4) / step).floor() * step,
      hi: ((hi + step / 4) / step).ceil() * step,
      step: step,
      w: size.width - _left - _right,
      h: size.height - _top - _bottom,
    );
  }

  /// The grid and its figures, and the starting figure dashed across.
  void _paintGrid(Canvas canvas, _HistoryScale s, double? start) {
    final grid = Paint()..color = TokenColors.chartGrid;
    for (var v = s.lo; v <= s.hi + 0.1; v += s.step) {
      canvas.drawLine(Offset(_left, s.y(v)), Offset(_left + s.w, s.y(v)), grid);
      paintWorkingText(
        canvas,
        StatsFormat.whole(v),
        Offset(0, s.y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: _left - 6,
      );
    }
    if (start != null) {
      paintDashedLine(
        canvas,
        Offset(_left, s.y(start)),
        Offset(_left + s.w, s.y(start)),
        TokenColors.chartReference,
        dash: 3,
        gap: 5,
      );
    }
  }

  /// The give or take, as a band either side of the line, over each run of
  /// days that has one. A day whose figure is flagged has none.
  void _paintBands(Canvas canvas, _HistoryScale s, List<BmrHistoryDay> days) {
    final shade = Paint()
      ..color = TokenColors.accentLight.withValues(alpha: 0.14);
    for (var i = 0; i < days.length; i++) {
      if (days[i].plusMinus == null) continue;
      var end = i;
      while (end + 1 < days.length && days[end + 1].plusMinus != null) {
        end++;
      }
      final run = days.sublist(i, end + 1);
      if (run.length > 1) {
        final band = Path()
          ..moveTo(
            s.x(run.first),
            s.y(run.first.estimate! + run.first.plusMinus!),
          );
        for (final d in run.skip(1)) {
          band.lineTo(s.x(d), s.y(d.estimate! + d.plusMinus!));
        }
        for (final d in run.reversed) {
          band.lineTo(s.x(d), s.y(d.estimate! - d.plusMinus!));
        }
        band.close();
        canvas.drawPath(band, shade);
      }
      i = end;
    }
  }

  /// The figure day by day, a dot on each flagged day and on the latest.
  void _paintLine(Canvas canvas, _HistoryScale s, List<BmrHistoryDay> days) {
    final line = Path()..moveTo(s.x(days.first), s.y(days.first.estimate!));
    for (final d in days.skip(1)) {
      line.lineTo(s.x(d), s.y(d.estimate!));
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
      final at = Offset(s.x(d), s.y(d.estimate!));
      canvas.drawCircle(at, 4, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 3, Paint()..color = TokenColors.statusWarning);
    }
    final end = Offset(s.x(days.last), s.y(days.last.estimate!));
    if (!(days.last.held ?? false)) {
      canvas.drawCircle(end, 5, Paint()..color = TokenColors.chartWeight);
    }
  }

  @override
  bool shouldRepaint(_HistoryPainter old) => old.b != b;
}

/// Where the history chart puts a day and a figure.
class _HistoryScale {
  const _HistoryScale({
    required this.first,
    required this.span,
    required this.lo,
    required this.hi,
    required this.step,
    required this.w,
    required this.h,
  });

  /// The first day, as a day number, and the days to the last.
  final int first;
  final int span;
  final double lo;
  final double hi;

  /// The gap between grid lines.
  final double step;

  /// The plot's width and height.
  final double w;
  final double h;

  double x(BmrHistoryDay d) =>
      _HistoryPainter._left +
      w * (_dayNumber(ApiDate.parse(d.date!)) - first) / span;

  double y(num v) => _HistoryPainter._top + h - (v - lo) / (hi - lo) * h;
}
