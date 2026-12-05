part of 'bmr_working.dart';

// Resting burn's working: the weigh-ins, and the line the weight change
// is read along.

typedef _Point = (DateTime, double);

/// What the weigh-ins chart draws.
class _WeighIns {
  _WeighIns._({
    required this.used,
    required this.notUsed,
    required this.leftOut,
    required this.trend,
    required this.toCheck,
    required this.lines,
    required this.fromWeighIns,
  });

  /// The weigh-ins the change is read from: the ones on the line.
  final List<_Point> used;

  /// Weigh-ins that are right as far as anyone can tell, and not on the line.
  final List<_Point> notUsed;

  /// Weigh-ins left out as wrong.
  final List<_Point> leftOut;

  /// The weight trend, day by day, kept only where the sheet says it's behind
  /// the weigh-ins. Anywhere else it would be a line with no words to go with
  /// it.
  final List<_Point> trend;

  /// One of [used] that sits well off the line through the others.
  final _Point? toCheck;

  /// The line the change is read along: one straight stretch for each run of
  /// weigh-ins, or the one change read from the weight trend.
  final List<(_Point, _Point)> lines;

  /// Whether the change is read from the weigh-ins, not the weight trend.
  final bool fromWeighIns;

  /// A single weigh-in is a dot with nothing to compare it with, so no chart.
  bool get worthDrawing => used.length + notUsed.length + leftOut.length > 1;

  /// The first and last day the chart covers, as day numbers: the weigh-ins
  /// and the line through them set them.
  (int, int)? get daysShown {
    final days = [
      for (final p in [
        ...used,
        ...notUsed,
        ...leftOut,
        for (final line in lines) ...[line.$1, line.$2],
      ])
        _dayNumber(p.$1),
    ];
    return days.isEmpty ? null : (days.reduce(math.min), days.reduce(math.max));
  }

  /// The weight trend across the days shown, in date order.
  List<_Point> get trendShown {
    final shown = daysShown;
    if (shown == null) return const [];
    return [
      for (final p in trend)
        if (_dayNumber(p.$1) >= shown.$1 && _dayNumber(p.$1) <= shown.$2) p,
    ]..sort((a, c) => a.$1.compareTo(c.$1));
  }

  static _Point? _point(String? date, num? kg) =>
      date == null || kg == null ? null : (ApiDate.parse(date), kg.toDouble());

  static List<_Point> _points(List<BmrWeighIn>? weighIns) => [
    for (final w in weighIns ?? const <BmrWeighIn>[]) ?_point(w.date, w.kg),
  ];

  static _WeighIns of(Explanation e) {
    final b = e.bmr!;
    final fromWeighIns = b.fromWeighIns ?? true;
    final lines = <(_Point, _Point)>[
      for (final s in b.segments ?? const <BmrLineSegment>[])
        if ((_point(s.from, s.start), _point(s.to, s.end)) case (
          final a?,
          final z?,
        ))
          (a, z),
    ];
    if (lines.isEmpty && !fromWeighIns) {
      final from = _point(b.periodFrom, b.weightStart);
      final to = _point(b.periodTo, b.weightEnd);
      if (from != null && to != null) lines.add((from, to));
    }
    return _WeighIns._(
      used: _points(b.weighIns),
      notUsed: _points(b.weighInsApart),
      leftOut: _points(b.weighInsLeftOut),
      trend: [
        if (b.trendOff ?? false)
          for (final d in e.inputs ?? const <InputDay>[])
            ?_point(d.date, d.trend),
      ],
      toCheck: _point(b.weighInToCheck?.date, b.weighInToCheck?.kg),
      lines: lines,
      fromWeighIns: fromWeighIns,
    );
  }
}

/// The weigh-ins as dots and the line the change is read along; and, where the
/// weight trend disagrees with them, the trend dashed, so it shows how far
/// behind it is. Every mark is in the key.
class _WeighInsCard extends ConsumerWidget {
  const _WeighInsCard({required this.explanation});

  final Explanation explanation;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final b = explanation.bmr!;
    final data = _WeighIns.of(explanation);
    final heading = l10n.workingWeighInsHeading;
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
                painter: _WeighInsPainter(
                  data,
                  ref.watch(bodyWeightUnitProvider).symbol(l10n),
                ),
              ),
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          _KeyRow([
            if (data.used.isNotEmpty)
              _KeyItem(
                _Mark.dot,
                TokenColors.accentLight,
                data.notUsed.isEmpty && data.leftOut.isEmpty
                    ? l10n.workingKeyWeighIns
                    : l10n.workingKeyWeighInsUsed,
              ),
            if (data.lines.isNotEmpty)
              _KeyItem(
                _Mark.line,
                TokenColors.chartWeight,
                data.fromWeighIns
                    ? l10n.workingKeyChange
                    : l10n.workingKeyChangeTrend,
              ),
            if (data.notUsed.isNotEmpty)
              _KeyItem(
                _Mark.hollowDot,
                TokenColors.textMuted,
                l10n.workingKeyNotUsed,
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
            if (data.trendShown.length > 1)
              _KeyItem(
                _Mark.dashed,
                TokenColors.textMuted,
                l10n.workingKeyTrend,
              ),
          ]),
          if (b.weighInsNote case final note?) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(note, style: _muted),
          ],
        ],
      ),
    );
  }
}

class _WeighInsPainter extends CustomPainter {
  _WeighInsPainter(this.data, this.unit);

  /// The unit the weights are in: the body-weight unit (FR-MEAS-02).
  final String unit;

  final _WeighIns data;

  static const _left = 50.0;
  static const _right = 4.0;
  static const _top = 10.0;
  static const _bottom = 22.0;

  /// Room at each end, so a dot on the first or last day clears the labels.
  static const _inset = 8.0;

  @override
  void paint(Canvas canvas, Size size) {
    // The weigh-ins set the days shown; the trend is drawn only across them.
    final shown = data.daysShown;
    if (shown == null) return;
    final trend = data.trendShown;
    final s = _scale(size, shown, trend);
    _paintGrid(canvas, s);
    if (trend.length > 1) _paintTrend(canvas, s, trend);
    _paintWeighIns(canvas, s);
    _paintWarnings(canvas, s);
    paintWorkingText(
      canvas,
      _dayMonth.format(DateTime.utc(1970).add(Duration(days: s.first))),
      Offset(_left + _inset - 4, _top + s.h + 6),
      TokenColors.textMuted,
    );
    paintWorkingText(
      canvas,
      _dayMonth.format(DateTime.utc(1970).add(Duration(days: shown.$2))),
      Offset(_left, _top + s.h + 6),
      TokenColors.textMuted,
      alignRight: true,
      width: s.w,
    );
  }

  /// The weigh-ins and the line through them set the scale.
  _WeighInsScale _scale(Size size, (int, int) shown, List<_Point> trend) {
    final (first, last) = shown;
    final values = [
      for (final p in [
        ...data.used,
        ...data.notUsed,
        for (final line in data.lines) ...[line.$1, line.$2],
      ])
        p.$2,
    ];
    final trendValues = [for (final p in trend) p.$2];
    final leftOut = [for (final p in data.leftOut) p.$2];
    if (values.isEmpty) values.addAll(trendValues);
    if (values.isEmpty) values.addAll(leftOut);
    var lo = values.reduce(math.min);
    var hi = values.reduce(math.max);
    // A weigh-in left out joins the scale when it's near it. A slip far off
    // would flatten everything else, so it's pinned to the edge instead. The
    // weight trend, where it's drawn, always joins: how far it sits from the
    // weigh-ins is what the picture is there to show.
    final reach = math.max(1.5, hi - lo);
    final joining = [
      for (final v in leftOut)
        if (v >= lo - reach && v <= hi + reach) v,
      ...trendValues,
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
    // Room above and below, so no dot or line sits on the chart's edge.
    final room = (hi - lo) * 0.08;
    return _WeighInsScale(
      first: first,
      span: math.max(1, last - first),
      lo: lo - room,
      hi: hi + room,
      step: step,
      w: size.width - _left - _right,
      h: size.height - _top - _bottom,
    );
  }

  void _paintGrid(Canvas canvas, _WeighInsScale s) {
    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    final step = s.step;
    for (
      var v = (s.lo / step).ceil() * step;
      v <= s.hi + step / 100;
      v += step
    ) {
      canvas.drawLine(Offset(_left, s.y(v)), Offset(_left + s.w, s.y(v)), grid);
      paintWorkingText(
        canvas,
        '${step < 1 ? StatsFormat.oneDp(v) : StatsFormat.whole(v)} $unit',
        Offset(0, s.y(v) - 7),
        TokenColors.textMuted,
        alignRight: true,
        width: _left - 8,
      );
    }
  }

  void _paintTrend(Canvas canvas, _WeighInsScale s, List<_Point> trend) {
    final path = Path()..moveTo(s.x(trend.first.$1), s.y(trend.first.$2));
    for (final p in trend.skip(1)) {
      path.lineTo(s.x(p.$1), s.y(p.$2));
    }
    // Kept to the chart, with room for a line along its edge.
    canvas.save();
    canvas.clipRect(
      Rect.fromLTRB(_left, _top, _left + s.w, _top + s.h).inflate(1),
    );
    _dashedPath(canvas, path, TokenColors.textMuted, width: 1.5);
    canvas.restore();
  }

  /// The line the change is read along, then the weigh-ins not on it, then
  /// the ones on it.
  void _paintWeighIns(Canvas canvas, _WeighInsScale s) {
    final stroke = Paint()
      ..color = TokenColors.chartWeight
      ..strokeWidth = 2.5
      ..strokeCap = StrokeCap.round;
    for (final (a, z) in data.lines) {
      canvas.drawLine(
        Offset(s.x(a.$1), s.y(a.$2)),
        Offset(s.x(z.$1), s.y(z.$2)),
        stroke,
      );
    }
    for (final (date, v) in data.notUsed) {
      final at = Offset(s.x(date), s.y(v.clamp(s.lo, s.hi)));
      canvas.drawCircle(at, 4, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(
        at,
        3.5,
        Paint()
          ..color = TokenColors.textMuted
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.4,
      );
    }
    for (final (date, v) in data.used) {
      final at = Offset(s.x(date), s.y(v));
      canvas.drawCircle(at, 4.5, Paint()..color = TokenColors.bgBase);
      canvas.drawCircle(at, 3.5, Paint()..color = TokenColors.accentLight);
    }
  }

  /// The weigh-in to check, ringed, and the ones left out, crossed.
  void _paintWarnings(Canvas canvas, _WeighInsScale s) {
    final warning = Paint()
      ..color = TokenColors.statusWarning
      ..strokeWidth = 1.8
      ..strokeCap = StrokeCap.round
      ..style = PaintingStyle.stroke;
    if (data.toCheck case (final date, final v)) {
      canvas.drawCircle(Offset(s.x(date), s.y(v)), 8, warning);
    }
    for (final (date, v) in data.leftOut) {
      _paintLeftOut(canvas, s, date, v, warning);
    }
  }

  void _paintLeftOut(
    Canvas canvas,
    _WeighInsScale s,
    DateTime date,
    double v,
    Paint warning,
  ) {
    final pinned = v < s.lo || v > s.hi;
    final at = Offset(
      s.x(date),
      pinned ? (v > s.hi ? _top + 5 : _top + s.h - 5) : s.y(v),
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
    if (!pinned) return;
    // Off the scale: say what it was beside the mark.
    final label = '${StatsFormat.weighIn(v)} $unit ${v > s.hi ? '↑' : '↓'}';
    final onRight = at.dx < _left + s.w * 0.6;
    paintWorkingText(
      canvas,
      label,
      Offset(onRight ? at.dx + 9 : _left, at.dy - 7),
      TokenColors.statusWarning,
      alignRight: !onRight,
      width: onRight ? null : at.dx - 9 - _left,
    );
  }

  @override
  bool shouldRepaint(_WeighInsPainter old) =>
      old.data != data || old.unit != unit;
}

/// Where the weigh-ins chart puts a day and a weight.
class _WeighInsScale {
  const _WeighInsScale({
    required this.first,
    required this.span,
    required this.lo,
    required this.hi,
    required this.step,
    required this.w,
    required this.h,
  });

  /// The first day shown, as a day number, and the days to the last.
  final int first;
  final int span;
  final double lo;
  final double hi;

  /// The gap between grid lines.
  final double step;

  /// The plot's width and height.
  final double w;
  final double h;

  double x(DateTime d) =>
      _WeighInsPainter._left +
      _WeighInsPainter._inset +
      (w - 2 * _WeighInsPainter._inset) * (_dayNumber(d) - first) / span;

  double y(double v) => _WeighInsPainter._top + h - (v - lo) / (hi - lo) * h;
}
