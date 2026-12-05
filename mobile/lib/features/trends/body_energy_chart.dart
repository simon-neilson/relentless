import 'dart:math' as math;
import 'dart:ui' as ui;

import 'package:intl/intl.dart' hide TextDirection;
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../theme/tokens.g.dart';
import '../../ui/legend_chip.dart';
import '../stats/stats_format.dart';

/// The lines of the body and energy chart, each toggled on its own (FR-TRD-05).
enum ChartLine { weight, waist, deficit, bmr }

/// How each line is drawn (DESIGN.md §1, chart colours): they differ in
/// lightness and dash pattern, not just hue.
const chartStyles = {
  ChartLine.weight: LineStyle(color: TokenColors.chartWeight, width: 2.5),
  ChartLine.waist: LineStyle(color: TokenColors.chartWaist, width: 2.5),
  ChartLine.deficit: LineStyle(
    color: TokenColors.chartDeficit,
    width: 2,
    dash: (6, 4),
  ),
  ChartLine.bmr: LineStyle(color: TokenColors.chartBmr, width: 2, dash: (1, 4)),
};

/// The body and energy chart (FR-TRD-05), modelled on the old sheet's chart.
///
/// - Left axis: weight and waist, each as daily points with a trend line.
/// - Right axis: the daily balance (faint) and the smoothed deficit, Estimated
///   BMR (smoothed) with the Start BMR line, and target lines.
/// - Days with no food logged are shaded and reconstructed days are marked
///   (FR-TRD-03). The latest new low of each measurement is ringed (FR-TRD-04).
///
/// Pinch to zoom the period and drag to move along it; double-tap to see it
/// all again.
class BodyEnergyChart extends StatefulWidget {
  const BodyEnergyChart({
    super.key,
    required this.chart,
    required this.lines,
    required this.semanticLabel,
    this.labels = const ChartLabels(),
    this.height = 230,
  });

  final ChartResponse chart;
  final Set<ChartLine> lines;
  final String semanticLabel;
  final ChartLabels labels;
  final double height;

  @override
  State<BodyEnergyChart> createState() => _BodyEnergyChartState();
}

/// The words drawn on the chart, from the strings file.
class ChartLabels {
  const ChartLabels({
    this.leftUnit = 'kg · cm',
    this.rightUnit = 'kcal',
    this.startBmr = 'Starting estimate',
    this.newLow = 'New low',
  });

  final String leftUnit;
  final String rightUnit;
  final String startBmr;
  final String newLow;
}

class _BodyEnergyChartState extends State<BodyEnergyChart> {
  /// The visible part of the period, as fractions of it.
  double _start = 0;
  double _end = 1;
  double _baseStart = 0;
  double _baseEnd = 1;
  double _baseFocal = 0.5;

  @override
  void didUpdateWidget(BodyEnergyChart old) {
    super.didUpdateWidget(old);
    if (old.chart.window?.spec != widget.chart.window?.spec) {
      _start = 0;
      _end = 1;
    }
  }

  @override
  Widget build(BuildContext context) {
    final days = widget.chart.days ?? const <ChartDay>[];
    return Semantics(
      label: widget.semanticLabel,
      image: true,
      excludeSemantics: true,
      child: LayoutBuilder(
        builder: (context, constraints) => GestureDetector(
          onDoubleTap: () => setState(() {
            _start = 0;
            _end = 1;
          }),
          onScaleStart: (details) {
            _baseStart = _start;
            _baseEnd = _end;
            _baseFocal = details.localFocalPoint.dx / constraints.maxWidth;
          },
          onScaleUpdate: (details) {
            if (days.length < 8) return;
            final baseSpan = _baseEnd - _baseStart;
            // At least a week stays in view.
            final minSpan = 7 / days.length;
            final span = (baseSpan / details.scale).clamp(minSpan, 1.0);
            // The day under the fingers when the gesture began stays under them,
            // so pinching zooms around it and dragging moves along the period.
            final anchor = _baseStart + baseSpan * _baseFocal;
            final focal = details.localFocalPoint.dx / constraints.maxWidth;
            final start = (anchor - span * focal).clamp(0.0, 1.0 - span);
            setState(() {
              _start = start;
              _end = start + span;
            });
          },
          child: CustomPaint(
            size: Size(constraints.maxWidth, widget.height),
            painter: BodyEnergyPainter(
              chart: widget.chart,
              lines: widget.lines,
              start: _start,
              end: _end,
              labels: widget.labels,
            ),
          ),
        ),
      ),
    );
  }
}

class BodyEnergyPainter extends CustomPainter {
  BodyEnergyPainter({
    required this.chart,
    required this.lines,
    required this.start,
    required this.end,
    required this.labels,
  });

  final ChartResponse chart;
  final Set<ChartLine> lines;
  final double start;
  final double end;
  final ChartLabels labels;

  static const _left = 30.0;
  static const _right = 34.0;
  static const _top = 16.0;
  static const _bottom = 26.0;

  @override
  void paint(Canvas canvas, Size size) {
    final all = chart.days ?? const <ChartDay>[];
    if (all.isEmpty) return;
    final f = _Frame(chart, lines, start, end, size);
    _paintDayMarks(canvas, f);
    _paintAxes(canvas, f);
    _paintReferenceLines(canvas, f);
    _paintEnergyLines(canvas, f);
    if (lines.contains(ChartLine.weight)) {
      _paintMeasurement(
        canvas,
        f,
        ChartLine.weight,
        trend: (d) => d.weightTrend,
        value: (d) => d.weight,
        newLow: (d) => d.weightNewLow,
        area: true,
      );
    }
    if (lines.contains(ChartLine.waist)) {
      _paintMeasurement(
        canvas,
        f,
        ChartLine.waist,
        trend: (d) => d.waistTrend,
        value: (d) => d.waist,
        newLow: (d) => d.waistNewLow,
      );
    }
    _paintDatesAndUnits(canvas, f, size);
  }

  /// Days with no food logged are shaded, and reconstructed days marked
  /// (FR-TRD-03).
  void _paintDayMarks(Canvas canvas, _Frame f) {
    final band = Paint()..color = TokenColors.surfaceFaint;
    final dayWidth = f.n <= 1 ? f.plot.width : f.plot.width / (f.n - 1);
    for (var i = 0; i < f.n; i++) {
      if (!(f.days[i].logged ?? false)) {
        canvas.drawRect(
          Rect.fromLTWH(
            f.x(i) - dayWidth / 2,
            f.plot.top,
            dayWidth,
            f.plot.height,
          ),
          band,
        );
      }
      if (f.days[i].reconstructed ?? false) {
        final p = Offset(f.x(i), f.plot.bottom + 4);
        canvas.drawPath(
          Path()
            ..moveTo(p.dx, p.dy - 3)
            ..lineTo(p.dx + 3, p.dy)
            ..lineTo(p.dx, p.dy + 3)
            ..lineTo(p.dx - 3, p.dy)
            ..close(),
          Paint()..color = TokenColors.accentBlue,
        );
      }
    }
  }

  /// The grid on the left axis, and the kcal labels and zero line on the
  /// right.
  void _paintAxes(Canvas canvas, _Frame f) {
    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    if (f.leftValues.isNotEmpty) {
      for (var v = f.leftMin; v <= f.leftMax + 1e-9; v += f.leftStep) {
        canvas.drawLine(
          Offset(f.plot.left, f.yLeft(v)),
          Offset(f.plot.right, f.yLeft(v)),
          grid,
        );
        _text(
          canvas,
          _fmtAxis(v),
          Offset(f.plot.left - 4, f.yLeft(v)),
          align: _Align.right,
        );
      }
    }
    if (!f.kcalShown) return;
    for (var v = f.rightMin; v <= f.rightMax + 1e-9; v += f.rightStep) {
      _text(
        canvas,
        _fmtKcal(v),
        Offset(f.plot.right + 4, f.yRight(v)),
        align: _Align.left,
      );
    }
    canvas.drawLine(
      Offset(f.plot.left, f.yRight(0)),
      Offset(f.plot.right, f.yRight(0)),
      _reference(),
    );
  }

  /// The Start BMR line and the goal lines, each dashed and labelled.
  void _paintReferenceLines(Canvas canvas, _Frame f) {
    final reference = _reference();
    void dashed(double y, String label, {required bool onRight}) {
      _dashedLine(canvas, f.plot, y, reference, (3, 5));
      _text(
        canvas,
        label,
        Offset(onRight ? f.plot.right - 2 : f.plot.left + 2, y - 7),
        align: onRight ? _Align.right : _Align.left,
        size: 9.5,
      );
    }

    if (lines.contains(ChartLine.bmr) && chart.startBmr != null) {
      dashed(
        f.yRight(chart.startBmr!),
        '${labels.startBmr} ${StatsFormat.whole(chart.startBmr)}',
        onRight: true,
      );
    }
    for (final t in f.weightTargets) {
      dashed(
        f.yLeft(t.value!),
        '${t.name ?? ''} ${StatsFormat.oneDp(t.value)}',
        onRight: false,
      );
    }
    if (lines.contains(ChartLine.deficit)) {
      for (final t in f.energyTargets) {
        if (t.value == null) continue;
        dashed(
          f.yRight(t.value!),
          '${t.name ?? ''} ${StatsFormat.whole(t.value)}',
          onRight: true,
        );
      }
    }
  }

  /// The right axis's lines: the daily balance (faint) under the smoothed
  /// deficit, and Estimated BMR with its low-confidence days flagged.
  void _paintEnergyLines(Canvas canvas, _Frame f) {
    List<Offset?> right(num? Function(ChartDay) value) => [
      for (var i = 0; i < f.n; i++) _pt(f.x(i), value(f.days[i]), f.yRight),
    ];
    if (lines.contains(ChartLine.deficit)) {
      _series(
        canvas,
        right((d) => d.balance),
        Paint()
          ..color = TokenColors.chartDeficit.withValues(alpha: 0.28)
          ..strokeWidth = 1
          ..style = PaintingStyle.stroke,
      );
      final style = chartStyles[ChartLine.deficit]!;
      _series(
        canvas,
        right((d) => d.balanceSmoothed),
        _stroke(style),
        dash: style.dash,
      );
    }
    if (lines.contains(ChartLine.bmr)) {
      final style = chartStyles[ChartLine.bmr]!;
      _series(canvas, right((d) => d.bmr), _stroke(style), dash: style.dash);
      // Low-confidence estimates are flagged, not hidden (SPEC §5.3).
      final warn = Paint()..color = TokenColors.statusWarning;
      for (var i = 0; i < f.n; i++) {
        final day = f.days[i];
        if ((day.bmrLowConfidence ?? false) && day.bmr != null) {
          canvas.drawCircle(Offset(f.x(i), f.yRight(day.bmr!)), 1.8, warn);
        }
      }
    }
  }

  /// A left-axis measurement: its daily points, then its trend over them,
  /// the latest value and the latest new low (FR-TRD-04).
  void _paintMeasurement(
    Canvas canvas,
    _Frame f,
    ChartLine line, {
    required num? Function(ChartDay) trend,
    required num? Function(ChartDay) value,
    required bool? Function(ChartDay) newLow,
    bool area = false,
  }) {
    final style = chartStyles[line]!;
    final trendPoints = [
      for (var i = 0; i < f.n; i++) _pt(f.x(i), trend(f.days[i]), f.yLeft),
    ];
    if (area) _area(canvas, trendPoints, f.plot);
    _points(canvas, [
      for (var i = 0; i < f.n; i++) _pt(f.x(i), value(f.days[i]), f.yLeft),
    ], style.color);
    _series(canvas, trendPoints, _stroke(style));
    _endDot(canvas, trendPoints, style.color);
    _newLow(canvas, f.days, f.x, newLow, value, f.yLeft);
  }

  /// Dates along the bottom, and the units at the top of each axis.
  void _paintDatesAndUnits(Canvas canvas, _Frame f, Size size) {
    final dates = [for (final d in f.days) DateTime.parse(d.date!)];
    final labelCount = math.min(5, f.n);
    final spanDays = dates.last.difference(dates.first).inDays;
    final format = spanDays > 70
        ? DateFormat('MMM', 'en_AU')
        : DateFormat('d MMM', 'en_AU');
    for (var k = 0; k < labelCount; k++) {
      final i = labelCount == 1
          ? 0
          : (k * (f.n - 1) / (labelCount - 1)).round();
      _text(
        canvas,
        format.format(dates[i]),
        Offset(f.x(i), size.height - 8),
        align: k == 0
            ? _Align.left
            : k == labelCount - 1
            ? _Align.right
            : _Align.center,
      );
    }
    _text(
      canvas,
      labels.leftUnit,
      const Offset(2, 6),
      align: _Align.left,
      size: 9.5,
    );
    if (f.kcalShown) {
      _text(
        canvas,
        labels.rightUnit,
        Offset(size.width - 2, 6),
        align: _Align.right,
        size: 9.5,
      );
    }
  }

  static Paint _reference() => Paint()
    ..color = TokenColors.chartReference
    ..strokeWidth = 1;

  static Offset? _pt(double x, num? v, double Function(num) y) =>
      v == null ? null : Offset(x, y(v));

  static Paint _stroke(LineStyle style) => Paint()
    ..color = style.color
    ..strokeWidth = style.width
    ..style = PaintingStyle.stroke
    ..strokeCap = StrokeCap.round
    ..strokeJoin = StrokeJoin.round;

  /// A line through the points, broken where there's no value.
  static void _series(
    Canvas canvas,
    List<Offset?> points,
    Paint paint, {
    (double, double)? dash,
  }) {
    var path = Path();
    var open = false;
    for (final p in points) {
      if (p == null) {
        open = false;
        continue;
      }
      if (open) {
        path.lineTo(p.dx, p.dy);
      } else {
        path.moveTo(p.dx, p.dy);
        open = true;
      }
    }
    if (dash != null) path = _dashPath(path, dash);
    canvas.drawPath(path, paint);
  }

  static void _area(Canvas canvas, List<Offset?> points, Rect plot) {
    final drawn = points.whereType<Offset>().toList();
    if (drawn.length < 2) return;
    final path = Path()..moveTo(drawn.first.dx, plot.bottom);
    for (final p in drawn) {
      path.lineTo(p.dx, p.dy);
    }
    path
      ..lineTo(drawn.last.dx, plot.bottom)
      ..close();
    canvas.drawPath(
      path,
      Paint()
        ..shader = ui.Gradient.linear(
          Offset(0, plot.top),
          Offset(0, plot.bottom),
          [
            TokenColors.accentLight.withValues(alpha: 0.28),
            TokenColors.accentLight.withValues(alpha: 0),
          ],
        ),
    );
  }

  static void _points(Canvas canvas, List<Offset?> points, Color color) {
    final paint = Paint()..color = color.withValues(alpha: 0.55);
    for (final p in points.whereType<Offset>()) {
      canvas.drawCircle(p, 1.6, paint);
    }
  }

  static void _endDot(Canvas canvas, List<Offset?> points, Color color) {
    final last = points.lastWhere((p) => p != null, orElse: () => null);
    if (last != null) canvas.drawCircle(last, 4, Paint()..color = color);
  }

  /// Rings the latest new low in view (FR-TRD-04).
  void _newLow(
    Canvas canvas,
    List<ChartDay> days,
    double Function(int) x,
    bool? Function(ChartDay) flag,
    num? Function(ChartDay) value,
    double Function(num) y,
  ) {
    for (var i = days.length - 1; i >= 0; i--) {
      if ((flag(days[i]) ?? false) && value(days[i]) != null) {
        final p = Offset(x(i), y(value(days[i])!));
        canvas.drawCircle(
          p,
          5,
          Paint()
            ..style = PaintingStyle.stroke
            ..strokeWidth = 1.5
            ..color = TokenColors.accentLight,
        );
        return;
      }
    }
  }

  static void _dashedLine(
    Canvas canvas,
    Rect plot,
    double y,
    Paint paint,
    (double, double) dash,
  ) {
    canvas.drawPath(
      _dashPath(
        Path()
          ..moveTo(plot.left, y)
          ..lineTo(plot.right, y),
        dash,
      ),
      paint..style = PaintingStyle.stroke,
    );
  }

  static Path _dashPath(Path source, (double, double) dash) {
    final out = Path();
    for (final metric in source.computeMetrics()) {
      var distance = 0.0;
      while (distance < metric.length) {
        final next = math.min(distance + dash.$1, metric.length);
        out.addPath(metric.extractPath(distance, next), Offset.zero);
        distance = next + dash.$2;
      }
    }
    return out;
  }

  static void _text(
    Canvas canvas,
    String text,
    Offset at, {
    required _Align align,
    double size = 10,
  }) {
    final painter = TextPainter(
      text: TextSpan(
        text: text,
        style: TokenText.caption.copyWith(
          fontSize: size,
          color: TokenColors.textMuted,
          fontFeatures: const [FontFeature.tabularFigures()],
        ),
      ),
      textDirection: TextDirection.ltr,
    )..layout();
    final dx = switch (align) {
      _Align.left => at.dx,
      _Align.right => at.dx - painter.width,
      _Align.center => at.dx - painter.width / 2,
    };
    painter.paint(canvas, Offset(dx, at.dy - painter.height / 2));
  }

  /// A range from below the lowest to above the highest value, on round steps.
  static (double, double, double) _niceRange(
    List<num> values, {
    required double minStep,
  }) {
    if (values.isEmpty) return (0, 1, 1);
    var low = values.reduce(math.min).toDouble();
    var high = values.reduce(math.max).toDouble();
    if (high - low < minStep) {
      low -= minStep / 2;
      high += minStep / 2;
    }
    final raw = (high - low) / 4;
    final magnitude = math
        .pow(10, (math.log(raw) / math.ln10).floor())
        .toDouble();
    final step = math.max(
      minStep,
      [1, 2, 2.5, 5, 10]
          .map((m) => m * magnitude)
          .firstWhere((s) => s >= raw, orElse: () => 10 * magnitude),
    );
    return ((low / step).floor() * step, (high / step).ceil() * step, step);
  }

  static String _fmtAxis(double v) =>
      v == v.roundToDouble() ? StatsFormat.whole(v) : StatsFormat.oneDp(v);

  static String _fmtKcal(double v) {
    if (v == 0) return '0';
    if (v.abs() >= 1000 && v % 1000 == 0) {
      return '${StatsFormat.whole(v / 1000)}k';
    }
    if (v.abs() >= 1000) return '${StatsFormat.oneDp(v / 1000)}k';
    return StatsFormat.whole(v);
  }

  @override
  bool shouldRepaint(BodyEnergyPainter old) =>
      old.chart != chart ||
      old.lines != lines ||
      old.start != start ||
      old.end != end;
}

/// Where everything goes for one paint: the days in view, the plot area and
/// both axes' scales.
class _Frame {
  factory _Frame(
    ChartResponse chart,
    Set<ChartLine> lines,
    double start,
    double end,
    Size size,
  ) {
    final all = chart.days ?? const <ChartDay>[];
    final first = (start * (all.length - 1)).floor();
    final last = (end * (all.length - 1)).ceil();
    final days = all.sublist(first, last + 1);
    final plot = Rect.fromLTRB(
      BodyEnergyPainter._left,
      BodyEnergyPainter._top,
      size.width - BodyEnergyPainter._right,
      size.height - BodyEnergyPainter._bottom,
    );

    final weightTargets = _weightTargets(chart, lines);
    final energyTargets = _energyTargets(chart);
    final left = _leftValues(days, lines, weightTargets);
    final right = _rightValues(chart, days, lines, energyTargets);
    return _Frame._(
      days: days,
      plot: plot,
      weightTargets: weightTargets,
      energyTargets: energyTargets,
      leftValues: left,
      leftRange: BodyEnergyPainter._niceRange(left, minStep: 1),
      rightRange: BodyEnergyPainter._niceRange(right, minStep: 500),
      // The kcal axis only when a kcal line is shown, so weight on its own
      // reads cleanly (app review, recommendation 16).
      kcalShown:
          lines.contains(ChartLine.deficit) || lines.contains(ChartLine.bmr),
    );
  }

  /// The weight goals, drawn when weight is shown.
  static List<TargetView> _weightTargets(
    ChartResponse chart,
    Set<ChartLine> lines,
  ) => [
    if (lines.contains(ChartLine.weight))
      for (final t in chart.targets ?? const <TargetView>[])
        if ((t.metric == 'weight.trend' || t.metric == 'weight') &&
            t.value != null)
          t,
  ];

  /// The deficit goals, drawn when the deficit is shown.
  static List<TargetView> _energyTargets(ChartResponse chart) => [
    for (final t in chart.targets ?? const <TargetView>[])
      if (t.metric == 'energy.balanceSmoothed' || t.metric == 'energy.balance')
        t,
  ];

  /// Left axis: kg and cm, with the weight goals.
  static List<num> _leftValues(
    List<ChartDay> days,
    Set<ChartLine> lines,
    List<TargetView> weightTargets,
  ) => [
    for (final d in days) ...[
      if (lines.contains(ChartLine.weight)) ...[?d.weight, ?d.weightTrend],
      if (lines.contains(ChartLine.waist)) ...[?d.waist, ?d.waistTrend],
    ],
    for (final t in weightTargets) t.value!,
  ];

  /// Right axis: kcal, always including 0.
  static List<num> _rightValues(
    ChartResponse chart,
    List<ChartDay> days,
    Set<ChartLine> lines,
    List<TargetView> energyTargets,
  ) => [
    0,
    for (final d in days) ...[
      if (lines.contains(ChartLine.deficit)) ...[
        ?d.balance,
        ?d.balanceSmoothed,
      ],
      if (lines.contains(ChartLine.bmr)) ?d.bmr,
    ],
    if (lines.contains(ChartLine.bmr)) ?chart.startBmr,
    if (lines.contains(ChartLine.deficit))
      for (final t in energyTargets) ?t.value,
  ];

  _Frame._({
    required this.days,
    required this.plot,
    required this.weightTargets,
    required this.energyTargets,
    required this.leftValues,
    required (double, double, double) leftRange,
    required (double, double, double) rightRange,
    required this.kcalShown,
  }) : leftMin = leftRange.$1,
       leftMax = leftRange.$2,
       leftStep = leftRange.$3,
       rightMin = rightRange.$1,
       rightMax = rightRange.$2,
       rightStep = rightRange.$3;

  final List<ChartDay> days;
  final Rect plot;
  final List<TargetView> weightTargets;
  final List<TargetView> energyTargets;

  /// Every value on the left axis; with none, it has no grid.
  final List<num> leftValues;
  final double leftMin;
  final double leftMax;
  final double leftStep;
  final double rightMin;
  final double rightMax;
  final double rightStep;
  final bool kcalShown;

  int get n => days.length;

  double x(int i) =>
      n == 1 ? plot.center.dx : plot.left + plot.width * i / (n - 1);

  double yLeft(num v) =>
      plot.bottom - (v - leftMin) / (leftMax - leftMin) * plot.height;

  double yRight(num v) =>
      plot.bottom - (v - rightMin) / (rightMax - rightMin) * plot.height;
}

enum _Align { left, right, center }
