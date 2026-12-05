import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart' show listEquals;
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'motion.dart';

/// One day on a [GoalChart]: the day's reading, if any, and the trend
/// through it, if any. A new low or high is flagged by the server
/// (FR-TRD-04).
@immutable
class ChartPoint {
  const ChartPoint({
    required this.date,
    this.value,
    this.trend,
    this.newLow = false,
    this.newHigh = false,
  });

  final DateTime date;
  final double? value;
  final double? trend;
  final bool newLow;
  final bool newHigh;

  /// What the chart reads out for the day: the trend where there is one.
  double? get shown => trend ?? value;

  @override
  bool operator ==(Object other) =>
      other is ChartPoint &&
      other.date == date &&
      other.value == value &&
      other.trend == trend &&
      other.newLow == newLow &&
      other.newHigh == newHigh;

  @override
  int get hashCode => Object.hash(date, value, trend, newLow, newHigh);
}

/// The pace corridor at one day (FR-GOAL-16): where on pace runs, from
/// [low] to [high].
typedef CorridorPoint = ({DateTime date, double low, double high});

/// A point called out on the line, such as a milestone reached.
typedef ChartMarker = ({DateTime date, double value, String label});

/// A straight line at a rate (FR-GOAL-16): through the days shown, and on
/// a goal by a date carried on from today to the date at that rate. [label]
/// is written by its end, such as where it lands; with a label the line runs
/// past today, which gets a line of its own.
typedef ChartProjection = ({
  DateTime from,
  double fromValue,
  DateTime to,
  double toValue,
  String? label,
});

/// The chart's words, passed in so the widget stays free of strings.
@immutable
class GoalChartLabels {
  const GoalChartLabels({
    required this.newLow,
    required this.newHigh,
    this.comparison,
    this.today,
    this.readingAndTrend,
  });

  final String newLow;
  final String newHigh;

  /// What the comparison series is: "last period" or "last year".
  final String? comparison;

  /// Over the line at today, where the chart runs on past it.
  final String? today;

  /// The scrub cursor's words for a day with both a reading and a trend,
  /// such as "87.3 · trend 87.8"; without it the cursor gives the trend.
  final String Function(String reading, String trend)? readingAndTrend;
}

/// The line chart for a goal and for any metric (DESIGN.md §6 `GoalChart`,
/// SPEC FR-GOAL-16, FR-TRD-14): readings as dots, the trend with a soft
/// area fill, the target line, and optionally the pace corridor, your normal,
/// a comparison series laid over by day, and markers. With [bars] the
/// readings are bars from zero, as for a count.
///
/// The frame (axes, grid, target, corridor, normal) is there from the first
/// frame; on [reveal] the line draws in from its start, the readings fade in
/// behind it and the latest point pulses twice (§4). Dragging scrubs: the
/// cursor snaps to the nearest day with data, [onScrub] gets that day (null
/// when the finger lifts) for the chart's headline, and a tick plays per day.
class GoalChart extends StatefulWidget {
  const GoalChart({
    super.key,
    required this.points,
    required this.format,
    required this.formatDate,
    required this.labels,
    required this.semanticsLabel,
    this.colour = TokenColors.chartWeight,
    this.target,
    this.corridor = const [],
    this.normal,
    this.comparison = const [],
    this.markers = const [],
    this.projection,
    this.bars = false,
    this.height = 200,
    this.reveal = false,
    this.onScrub,
  });

  final List<ChartPoint> points;
  final String Function(double value) format;
  final String Function(DateTime date) formatDate;
  final GoalChartLabels labels;
  final String semanticsLabel;
  final Color colour;
  final double? target;
  final List<CorridorPoint> corridor;

  /// Your normal, behind the line (FR-TRD-13).
  final ({double low, double high})? normal;

  /// Last period or last year, laid over the same days by position: its
  /// first day lines up with [points]' first.
  final List<ChartPoint> comparison;
  final List<ChartMarker> markers;

  /// A straight line at the rate shown, dashed; see [ChartProjection].
  final ChartProjection? projection;
  final bool bars;
  final double height;
  final bool reveal;
  final ValueChanged<ChartPoint?>? onScrub;

  @override
  State<GoalChart> createState() => _GoalChartState();
}

class _GoalChartState extends State<GoalChart> with TickerProviderStateMixin {
  late final AnimationController _draw = AnimationController(
    vsync: this,
    duration: TokenMotion.reveal,
  );
  late final AnimationController _pulse = AnimationController(
    vsync: this,
    duration: const Duration(milliseconds: 900),
  );
  bool _started = false;
  int? _scrub;

  @override
  void didChangeDependencies() {
    super.didChangeDependencies();
    if (_started) return;
    _started = true;
    if (!widget.reveal || reduceMotion(context)) {
      _draw.value = 1;
      return;
    }
    _draw.forward().whenComplete(_pulseTwice);
  }

  Future<void> _pulseTwice() async {
    for (var i = 0; i < 2 && mounted; i++) {
      await _pulse.forward(from: 0).orCancel.catchError((_) {});
    }
    if (mounted) _pulse.value = 0;
  }

  @override
  void dispose() {
    _draw.dispose();
    _pulse.dispose();
    super.dispose();
  }

  void _scrubTo(Offset local, double width) {
    final i = GoalChartPainter.nearestDay(widget.points, local.dx, width);
    if (i == null || i == _scrub) return;
    Haptics.tick();
    setState(() => _scrub = i);
    widget.onScrub?.call(widget.points[i]);
  }

  void _endScrub() {
    if (_scrub == null) return;
    setState(() => _scrub = null);
    widget.onScrub?.call(null);
  }

  @override
  Widget build(BuildContext context) {
    return Semantics(
      label: widget.semanticsLabel,
      image: true,
      excludeSemantics: true,
      child: SizedBox(
        height: widget.height,
        child: LayoutBuilder(
          builder: (context, constraints) {
            final width = constraints.maxWidth;
            return GestureDetector(
              key: const ValueKey('goalChart'),
              behavior: HitTestBehavior.opaque,
              onHorizontalDragStart: (d) => _scrubTo(d.localPosition, width),
              onHorizontalDragUpdate: (d) => _scrubTo(d.localPosition, width),
              onHorizontalDragEnd: (_) => _endScrub(),
              onHorizontalDragCancel: _endScrub,
              onLongPressStart: (d) => _scrubTo(d.localPosition, width),
              onLongPressMoveUpdate: (d) => _scrubTo(d.localPosition, width),
              onLongPressEnd: (_) => _endScrub(),
              child: AnimatedBuilder(
                animation: Listenable.merge([_draw, _pulse]),
                builder: (context, _) => CustomPaint(
                  size: Size.infinite,
                  painter: GoalChartPainter(
                    points: widget.points,
                    colour: widget.colour,
                    target: widget.target,
                    corridor: widget.corridor,
                    normal: widget.normal,
                    comparison: widget.comparison,
                    markers: widget.markers,
                    projection: widget.projection,
                    bars: widget.bars,
                    format: widget.format,
                    formatDate: widget.formatDate,
                    labels: widget.labels,
                    drawn: TokenMotion.emphasized.transform(_draw.value),
                    pulse: _pulse.value,
                    scrub: _scrub,
                  ),
                ),
              ),
            );
          },
        ),
      ),
    );
  }
}

/// Paints a [GoalChart] at a point in its draw-in.
class GoalChartPainter extends CustomPainter {
  GoalChartPainter({
    required this.points,
    required this.colour,
    required this.format,
    required this.formatDate,
    required this.labels,
    this.target,
    this.corridor = const [],
    this.normal,
    this.comparison = const [],
    this.markers = const [],
    this.projection,
    this.bars = false,
    this.drawn = 1,
    this.pulse = 0,
    this.scrub,
  });

  final List<ChartPoint> points;
  final Color colour;
  final String Function(double value) format;
  final String Function(DateTime date) formatDate;
  final GoalChartLabels labels;
  final double? target;
  final List<CorridorPoint> corridor;
  final ({double low, double high})? normal;
  final List<ChartPoint> comparison;
  final List<ChartMarker> markers;
  final ChartProjection? projection;
  final bool bars;

  /// How far the line has drawn in, 0 to 1.
  final double drawn;

  /// Where the latest point's pulse is, 0 to 1; 0 for none.
  final double pulse;

  /// The day being scrubbed, by index.
  final int? scrub;

  static const _left = 36.0;
  static const _top = 10.0;
  static const _bottom = 20.0;
  static const _right = 4.0;

  static Rect _plot(Size size) =>
      Rect.fromLTRB(_left, _top, size.width - _right, size.height - _bottom);

  /// The index of the day with data nearest to [dx], for scrubbing.
  static int? nearestDay(List<ChartPoint> points, double dx, double width) {
    final n = points.length;
    if (n == 0) return null;
    final plotWidth = width - _left - _right;
    final raw = n == 1 ? 0.0 : (dx - _left) / plotWidth * (n - 1);
    int? best;
    var bestGap = double.infinity;
    for (var i = 0; i < n; i++) {
      if (points[i].shown == null) continue;
      final gap = (i - raw).abs();
      if (gap < bestGap) {
        bestGap = gap;
        best = i;
      }
    }
    return best;
  }

  /// Every figure the chart can show, for its scale.
  List<double> _scaleValues() => [
    for (final p in points) ...[?p.value, ?p.trend],
    for (final p in comparison) ...[?p.value, ?p.trend],
    for (final c in corridor) ...[c.low, c.high],
    for (final m in markers) m.value,
    if (projection case final p?) ...[p.fromValue, p.toValue],
    ?target,
    if (normal case final b?) ...[b.low, b.high],
    if (bars) 0,
  ];

  @override
  void paint(Canvas canvas, Size size) {
    if (points.isEmpty) return;
    final s = _scale(size);
    if (s == null) return;
    _paintFrame(canvas, size, s);
    _paintComparison(canvas, s);
    _paintReadings(canvas, s);
    _paintTrend(canvas, s);
    _projection(canvas, s.plot, s.xDate, s.y);
    if (drawn >= 1) {
      _paintLatest(canvas, s);
      _paintMarkers(canvas, s);
      _paintNewLowOrHigh(canvas, s);
    }
    final n = points.length;
    if (scrub case final i? when i < n && points[i].shown != null) {
      _cursor(
        canvas,
        s.plot,
        Offset(s.xAt(i), s.y(points[i].shown!)),
        points[i],
        s.y,
      );
    }
  }

  /// The scale holds everything the chart can show, so nothing rescales as
  /// the line draws in. Null when there's nothing to show.
  _Scale? _scale(Size size) {
    final values = _scaleValues();
    if (values.isEmpty) return null;
    var low = values.reduce(math.min);
    var high = values.reduce(math.max);
    if (high == low) {
      high += 1;
      low -= bars ? 0 : 1;
    }
    final pad = (high - low) * 0.08;
    if (!bars) low -= pad;
    high += pad;
    final first = points.first.date;
    return _Scale(
      plot: _plot(size),
      count: points.length,
      first: first,
      days: math.max(1, points.last.date.difference(first).inDays),
      low: low,
      high: high,
      pad: pad,
    );
  }

  /// The frame, there from the first frame.
  void _paintFrame(Canvas canvas, Size size, _Scale s) {
    final plot = s.plot;
    final (low, high, pad) = (s.low, s.high, s.pad);
    final y = s.y;
    final first = s.first;
    final grid = Paint()..color = TokenColors.chartGrid;
    for (final v in [low + pad, (low + high) / 2, high - pad]) {
      canvas.drawLine(Offset(plot.left, y(v)), Offset(plot.right, y(v)), grid);
      _text(canvas, format(v), Offset(plot.left - 4, y(v)), right: true);
    }
    if (normal case final b?) {
      canvas.drawRect(
        Rect.fromLTRB(plot.left, y(b.high), plot.right, y(b.low)),
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.12),
      );
    }
    _paintCorridor(canvas, s);
    if (target case final t?) {
      _dashed(
        canvas,
        Offset(plot.left, y(t)),
        Offset(plot.right, y(t)),
        Paint()
          ..color = TokenColors.chartReference
          ..strokeWidth = 1,
        on: 5,
        off: 4,
      );
    }
    _text(canvas, formatDate(first), Offset(plot.left, size.height - 6));
    _text(
      canvas,
      formatDate(points.last.date),
      Offset(plot.right, size.height - 6),
      right: true,
    );
  }

  void _paintCorridor(Canvas canvas, _Scale s) {
    if (corridor.length < 2) return;
    final (plot, xDate, y) = (s.plot, s.xDate, s.y);
    final band = Path()
      ..moveTo(xDate(corridor.first.date), y(corridor.first.high));
    for (final c in corridor.skip(1)) {
      band.lineTo(xDate(c.date), y(c.high));
    }
    for (final c in corridor.reversed) {
      band.lineTo(xDate(c.date), y(c.low));
    }
    band.close();
    canvas
      ..save()
      ..clipRect(plot.inflate(1))
      ..drawPath(
        band,
        Paint()..color = TokenColors.accentLight.withValues(alpha: 0.16),
      )
      ..restore();
  }

  /// The comparison, faint and dashed, by position.
  void _paintComparison(Canvas canvas, _Scale s) {
    if (comparison.isEmpty) return;
    final n = points.length;
    final (xAt, y) = (s.xAt, s.y);
    final path = _line([
      for (var i = 0; i < comparison.length && i < n; i++)
        if (comparison[i].shown case final v?) Offset(xAt(i), y(v)),
    ]);
    for (final metric in path.computeMetrics()) {
      var d = 0.0;
      while (d < metric.length) {
        canvas.drawPath(
          metric.extractPath(d, math.min(d + 2, metric.length)),
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 1.4
            ..color = colour.withValues(alpha: 0.45),
        );
        d += 5;
      }
    }
  }

  /// The readings fade in behind the line.
  void _paintReadings(Canvas canvas, _Scale s) {
    final n = points.length;
    final (plot, xAt, y) = (s.plot, s.xAt, s.y);
    final readings = drawn.clamp(0.0, 1.0);
    final barWidth = math.max(1.5, plot.width / n * 0.6);
    for (var i = 0; i < n; i++) {
      final v = points[i].value;
      if (v == null) continue;
      if (bars) {
        final top = y(0) + (y(v) - y(0)) * readings;
        canvas.drawRRect(
          RRect.fromRectAndRadius(
            Rect.fromPoints(
              Offset(xAt(i) - barWidth / 2, top),
              Offset(xAt(i) + barWidth / 2, y(0)),
            ),
            const Radius.circular(1),
          ),
          Paint()..color = TokenColors.accentLight.withValues(alpha: 0.45),
        );
      } else {
        _reading(canvas, Offset(xAt(i), y(v)), readings, dense: n > 120);
      }
    }
  }

  /// The trend, drawn in from its start, with a soft fill under it.
  void _paintTrend(Canvas canvas, _Scale s) {
    final n = points.length;
    final (plot, xAt, y) = (s.plot, s.xAt, s.y);
    final trend = [
      for (var i = 0; i < n; i++)
        if (points[i].trend case final t?) Offset(xAt(i), y(t)),
    ];
    if (trend.length > 1) {
      final line = trimPath(_line(trend), drawn);
      final reach = trend.first.dx + (trend.last.dx - trend.first.dx) * drawn;
      final area = Path.from(line)
        ..lineTo(math.min(reach, trend.last.dx), plot.bottom)
        ..lineTo(trend.first.dx, plot.bottom)
        ..close();
      canvas
        ..drawPath(
          area,
          Paint()
            ..shader = ui.Gradient.linear(
              Offset(0, plot.top),
              Offset(0, plot.bottom),
              [colour.withValues(alpha: 0.18), colour.withValues(alpha: 0)],
            ),
        )
        ..drawPath(
          line,
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2.5
            ..strokeJoin = StrokeJoin.round
            ..strokeCap = StrokeCap.round
            ..color = colour,
        );
    }
  }

  /// The latest point, pulsing twice once the line is in.
  void _paintLatest(Canvas canvas, _Scale s) {
    final lastIndex = _lastWithData();
    if (lastIndex != null) {
      final at = Offset(s.xAt(lastIndex), s.y(points[lastIndex].shown!));
      if (pulse > 0) {
        canvas.drawCircle(
          at,
          4 + 10 * pulse,
          Paint()..color = colour.withValues(alpha: 0.35 * (1 - pulse)),
        );
      }
      canvas.drawCircle(at, 4, Paint()..color = colour);
    }
  }

  void _paintMarkers(Canvas canvas, _Scale s) {
    for (final m in markers) {
      final at = Offset(s.xDate(m.date), s.y(m.value));
      canvas
        ..drawCircle(at, 5, Paint()..color = TokenColors.bgBase)
        ..drawCircle(
          at,
          5,
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 2
            ..color = TokenColors.accentLight,
        );
      _text(
        canvas,
        m.label,
        at.translate(0, -14),
        centre: true,
        colour: TokenColors.accentLight,
      );
    }
  }

  /// The latest new low or high, called out once.
  void _paintNewLowOrHigh(Canvas canvas, _Scale s) {
    for (var i = points.length - 1; i >= 0; i--) {
      final p = points[i];
      final v = p.value ?? p.trend;
      if (v == null || !(p.newLow || p.newHigh)) continue;
      _pill(
        canvas,
        p.newLow ? labels.newLow : labels.newHigh,
        Offset(s.xAt(i), s.y(v)),
        s.plot,
        below: p.newLow,
      );
      break;
    }
  }

  int? _lastWithData() {
    for (var i = points.length - 1; i >= 0; i--) {
      if (points[i].shown != null) return i;
    }
    return null;
  }

  void _cursor(
    Canvas canvas,
    Rect plot,
    Offset at,
    ChartPoint p,
    double Function(double) y,
  ) {
    // A day with a reading and a trend shows both, joined.
    final reading = bars ? null : p.value;
    if (reading != null && p.trend != null) {
      final dot = Offset(at.dx, y(reading));
      canvas
        ..drawLine(
          dot,
          at,
          Paint()
            ..color = TokenColors.textPrimary.withValues(alpha: 0.5)
            ..strokeWidth = 1.5,
        )
        ..drawCircle(dot, 5.5, Paint()..color = TokenColors.bgBase)
        ..drawCircle(dot, 4, Paint()..color = TokenColors.textPrimary);
    }
    canvas
      ..drawLine(
        Offset(at.dx, plot.top),
        Offset(at.dx, plot.bottom),
        Paint()
          ..color = TokenColors.accentLight
          ..strokeWidth = 1,
      )
      ..drawCircle(at, 4.5, Paint()..color = TokenColors.bgBase)
      ..drawCircle(at, 2.5, Paint()..color = TokenColors.accentLight);
    final both = labels.readingAndTrend;
    final figure = reading != null && p.trend != null && both != null
        ? both(format(reading), format(p.trend!))
        : format(p.shown!);
    final text = _painter(
      '${formatDate(p.date)} · $figure',
      TokenText.caption.copyWith(
        color: TokenColors.textPrimary,
        fontWeight: FontWeight.w600,
      ),
    );
    final box = Size(text.width + 16, text.height + 8);
    final left = (at.dx - box.width / 2).clamp(
      plot.left,
      plot.right - box.width,
    );
    final rect = Rect.fromLTWH(left, plot.top - 6, box.width, box.height);
    canvas.drawRRect(
      RRect.fromRectAndRadius(rect, const Radius.circular(8)),
      Paint()..color = TokenColors.bgGlow,
    );
    text.paint(canvas, rect.topLeft.translate(8, 4));
  }

  void _pill(
    Canvas canvas,
    String label,
    Offset at,
    Rect plot, {
    required bool below,
  }) {
    final text = _painter(
      label,
      TokenText.caption.copyWith(
        color: TokenColors.textOnGradient,
        fontWeight: FontWeight.w700,
        fontSize: 11,
      ),
    );
    final box = Size(text.width + 14, text.height + 4);
    final left = (at.dx - box.width - 8).clamp(
      plot.left,
      plot.right - box.width,
    );
    final top = (below ? at.dy + 8 : at.dy - box.height - 8).clamp(
      plot.top,
      plot.bottom - box.height,
    );
    final rect = Rect.fromLTWH(left, top, box.width, box.height);
    canvas.drawRRect(
      RRect.fromRectAndRadius(rect, Radius.circular(box.height / 2)),
      Paint()
        ..shader = ui.Gradient.linear(
          rect.centerLeft,
          rect.centerRight,
          TokenGradients.brandColors,
          TokenGradients.brandStops,
        ),
    );
    text.paint(canvas, rect.topLeft.translate(7, 2));
  }

  /// A reading: a ring, so it reads apart from the trend line; a small dot
  /// where there are too many for rings.
  static void _reading(
    Canvas canvas,
    Offset at,
    double shown, {
    required bool dense,
  }) {
    final ink = TokenColors.textPrimary.withValues(alpha: 0.85 * shown);
    if (dense) {
      canvas.drawCircle(at, 1.8, Paint()..color = ink);
      return;
    }
    canvas
      ..drawCircle(
        at,
        2.8,
        Paint()..color = TokenColors.bgBase.withValues(alpha: shown),
      )
      ..drawCircle(
        at,
        2.8,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 1.3
          ..color = ink,
      );
  }

  /// The straight line at the rate shown: dashed, and where it runs on past
  /// today, a line at today and a ring with its label at the end.
  void _projection(
    Canvas canvas,
    Rect plot,
    double Function(DateTime) xDate,
    double Function(double) y,
  ) {
    final p = projection;
    if (p == null || drawn < 1) return;
    final from = Offset(xDate(p.from), y(p.fromValue));
    final to = Offset(xDate(p.to), y(p.toValue));
    final ink = TokenColors.textPrimary.withValues(alpha: 0.9);
    final label = p.label;
    if (label != null) _today(canvas, plot, from.dx);
    _dashed(
      canvas,
      from,
      to,
      Paint()
        ..color = ink
        ..strokeWidth = 2
        ..strokeCap = StrokeCap.round,
      on: 6,
      off: 5,
    );
    if (label == null) return;
    canvas
      ..drawCircle(to, 4.5, Paint()..color = TokenColors.bgBase)
      ..drawCircle(
        to,
        4.5,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = 2
          ..color = ink,
      );
    final text = _painter(
      label,
      TokenText.caption.copyWith(
        color: TokenColors.textPrimary,
        fontWeight: FontWeight.w600,
      ),
    );
    final below = to.dy + 10 + text.height < plot.bottom;
    text.paint(
      canvas,
      Offset(
        (to.dx - text.width).clamp(plot.left, plot.right - text.width),
        below ? to.dy + 8 : to.dy - 8 - text.height,
      ),
    );
  }

  /// A faint line at today, named, where the chart runs on past it.
  void _today(Canvas canvas, Rect plot, double x) {
    canvas.drawLine(
      Offset(x, plot.top),
      Offset(x, plot.bottom),
      Paint()
        ..color = TokenColors.textPrimary.withValues(alpha: 0.25)
        ..strokeWidth = 1,
    );
    if (labels.today case final today?) {
      _text(canvas, today, Offset(x, plot.top + 4), centre: true);
    }
  }

  static Path _line(List<Offset> points) {
    final path = Path();
    for (final (i, p) in points.indexed) {
      i == 0 ? path.moveTo(p.dx, p.dy) : path.lineTo(p.dx, p.dy);
    }
    return path;
  }

  static void _dashed(
    Canvas canvas,
    Offset from,
    Offset to,
    Paint paint, {
    required double on,
    required double off,
  }) {
    final length = (to - from).distance;
    final step = (to - from) / length;
    for (var d = 0.0; d < length; d += on + off) {
      canvas.drawLine(
        from + step * d,
        from + step * math.min(d + on, length),
        paint,
      );
    }
  }

  static TextPainter _painter(String text, TextStyle style) => TextPainter(
    text: TextSpan(text: text, style: style),
    textDirection: TextDirection.ltr,
  )..layout();

  static void _text(
    Canvas canvas,
    String text,
    Offset at, {
    bool right = false,
    bool centre = false,
    Color colour = TokenColors.textMuted,
  }) {
    final painter = _painter(
      text,
      TokenText.caption.copyWith(fontSize: 10, color: colour),
    );
    final dx = right
        ? at.dx - painter.width
        : centre
        ? at.dx - painter.width / 2
        : at.dx;
    painter.paint(canvas, Offset(dx, at.dy - painter.height / 2));
  }

  @override
  bool shouldRepaint(GoalChartPainter old) =>
      old.drawn != drawn ||
      old.projection != projection ||
      old.pulse != pulse ||
      old.scrub != scrub ||
      old.colour != colour ||
      old.target != target ||
      old.bars != bars ||
      old.normal != normal ||
      !listEquals(old.points, points) ||
      !listEquals(old.comparison, comparison) ||
      !listEquals(old.corridor, corridor) ||
      !listEquals(old.markers, markers);
}

class _Scale {
  const _Scale({
    required this.plot,
    required this.count,
    required this.first,
    required this.days,
    required this.low,
    required this.high,
    required this.pad,
  });

  final Rect plot;

  /// How many days the chart has.
  final int count;
  final DateTime first;
  final int days;
  final double low;
  final double high;
  final double pad;

  double xAt(int i) =>
      count == 1 ? plot.center.dx : plot.left + plot.width * i / (count - 1);

  double xDate(DateTime d) =>
      plot.left + plot.width * d.difference(first).inDays / days;

  double y(double v) => plot.bottom - (v - low) / (high - low) * plot.height;
}
