import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart' show listEquals;
import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'motion.dart';

part 'goal_chart_layers.dart';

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
    this.soFar = false,
  });

  final DateTime date;
  final double? value;
  final double? trend;
  final bool newLow;
  final bool newHigh;

  /// The period is still under way, so [value] is its figure so far: drawn
  /// as an outlined bar.
  final bool soFar;

  /// What the chart reads out for the day: the trend where there is one.
  double? get shown => trend ?? value;

  @override
  bool operator ==(Object other) =>
      other is ChartPoint &&
      other.date == date &&
      other.value == value &&
      other.trend == trend &&
      other.newLow == newLow &&
      other.newHigh == newHigh &&
      other.soFar == soFar;

  @override
  int get hashCode => Object.hash(date, value, trend, newLow, newHigh, soFar);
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
