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
    final first = (start * (all.length - 1)).floor();
    final last = (end * (all.length - 1)).ceil();
    final days = all.sublist(first, last + 1);
    final plot = Rect.fromLTRB(
      _left,
      _top,
      size.width - _right,
      size.height - _bottom,
    );
    final n = days.length;
    double x(int i) =>
        n == 1 ? plot.center.dx : plot.left + plot.width * i / (n - 1);

    // --- Left axis: kg and cm, with a weight goal when weight is shown.
    final weightTargets = [
      if (lines.contains(ChartLine.weight))
        for (final t in chart.targets ?? const <TargetView>[])
          if ((t.metric == 'weight.trend' || t.metric == 'weight') &&
              t.value != null)
            t,
    ];
    final left = <num>[
      for (final d in days) ...[
        if (lines.contains(ChartLine.weight)) ...[?d.weight, ?d.weightTrend],
        if (lines.contains(ChartLine.waist)) ...[?d.waist, ?d.waistTrend],
      ],
      for (final t in weightTargets) t.value!,
    ];
    final (leftMin, leftMax, leftStep) = _niceRange(left, minStep: 1);
    double yLeft(num v) =>
        plot.bottom - (v - leftMin) / (leftMax - leftMin) * plot.height;

    // --- Right axis: kcal, always including 0.
    final targets = [
      for (final t in chart.targets ?? const <TargetView>[])
        if (t.metric == 'energy.balanceSmoothed' ||
            t.metric == 'energy.balance')
          t,
    ];
    final right = <num>[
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
        for (final t in targets) ?t.value,
    ];
    final (rightMin, rightMax, rightStep) = _niceRange(right, minStep: 500);
    double yRight(num v) =>
        plot.bottom - (v - rightMin) / (rightMax - rightMin) * plot.height;

    // --- Missing and reconstructed days (FR-TRD-03).
    final band = Paint()..color = const Color(0x08FFFFFF);
    final dayWidth = n <= 1 ? plot.width : plot.width / (n - 1);
    for (var i = 0; i < n; i++) {
      if (!(days[i].logged ?? false)) {
        canvas.drawRect(
          Rect.fromLTWH(x(i) - dayWidth / 2, plot.top, dayWidth, plot.height),
          band,
        );
      }
      if (days[i].reconstructed ?? false) {
        final p = Offset(x(i), plot.bottom + 4);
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

    // --- Grid on the left axis, and the zero line on the right.
    final grid = Paint()
      ..color = TokenColors.chartGrid
      ..strokeWidth = 1;
    if (left.isNotEmpty) {
      for (var v = leftMin; v <= leftMax + 1e-9; v += leftStep) {
        canvas.drawLine(
          Offset(plot.left, yLeft(v)),
          Offset(plot.right, yLeft(v)),
          grid,
        );
        _text(
          canvas,
          _fmtAxis(v),
          Offset(plot.left - 4, yLeft(v)),
          align: _Align.right,
        );
      }
    }
    // The kcal axis only when a kcal line is shown, so weight on its own
    // reads cleanly (app review, recommendation 16).
    final kcalShown =
        lines.contains(ChartLine.deficit) || lines.contains(ChartLine.bmr);
    final reference = Paint()
      ..color = TokenColors.chartReference
      ..strokeWidth = 1;
    if (kcalShown) {
      for (var v = rightMin; v <= rightMax + 1e-9; v += rightStep) {
        _text(
          canvas,
          _fmtKcal(v),
          Offset(plot.right + 4, yRight(v)),
          align: _Align.left,
        );
      }
      canvas.drawLine(
        Offset(plot.left, yRight(0)),
        Offset(plot.right, yRight(0)),
        reference,
      );
    }
    if (lines.contains(ChartLine.bmr) && chart.startBmr != null) {
      _dashedLine(canvas, plot, yRight(chart.startBmr!), reference, (3, 5));
      _text(
        canvas,
        '${labels.startBmr} ${StatsFormat.whole(chart.startBmr)}',
        Offset(plot.right - 2, yRight(chart.startBmr!) - 7),
        align: _Align.right,
        size: 9.5,
      );
    }
    for (final t in weightTargets) {
      _dashedLine(canvas, plot, yLeft(t.value!), reference, (3, 5));
      _text(
        canvas,
        '${t.name ?? ''} ${StatsFormat.oneDp(t.value)}',
        Offset(plot.left + 2, yLeft(t.value!) - 7),
        align: _Align.left,
        size: 9.5,
      );
    }
    if (lines.contains(ChartLine.deficit)) {
      for (final t in targets) {
        if (t.value == null) continue;
        _dashedLine(canvas, plot, yRight(t.value!), reference, (3, 5));
        _text(
          canvas,
          '${t.name ?? ''} ${StatsFormat.whole(t.value)}',
          Offset(plot.right - 2, yRight(t.value!) - 7),
          align: _Align.right,
          size: 9.5,
        );
      }
    }

    // --- Right-axis lines.
    if (lines.contains(ChartLine.deficit)) {
      _series(
        canvas,
        [for (var i = 0; i < n; i++) _pt(x(i), days[i].balance, yRight)],
        Paint()
          ..color = TokenColors.chartDeficit.withValues(alpha: 0.28)
          ..strokeWidth = 1
          ..style = PaintingStyle.stroke,
      );
      _series(
        canvas,
        [
          for (var i = 0; i < n; i++)
            _pt(x(i), days[i].balanceSmoothed, yRight),
        ],
        _stroke(chartStyles[ChartLine.deficit]!),
        dash: chartStyles[ChartLine.deficit]!.dash,
      );
    }
    if (lines.contains(ChartLine.bmr)) {
      _series(
        canvas,
        [for (var i = 0; i < n; i++) _pt(x(i), days[i].bmr, yRight)],
        _stroke(chartStyles[ChartLine.bmr]!),
        dash: chartStyles[ChartLine.bmr]!.dash,
      );
      // Low-confidence estimates are flagged, not hidden (SPEC §5.3).
      final warn = Paint()..color = TokenColors.statusWarning;
      for (var i = 0; i < n; i++) {
        if ((days[i].bmrLowConfidence ?? false) && days[i].bmr != null) {
          canvas.drawCircle(Offset(x(i), yRight(days[i].bmr!)), 1.8, warn);
        }
      }
    }

    // --- Left-axis lines: points, then the trend over them.
    if (lines.contains(ChartLine.weight)) {
      final trend = [
        for (var i = 0; i < n; i++) _pt(x(i), days[i].weightTrend, yLeft),
      ];
      _area(canvas, trend, plot);
      _points(canvas, [
        for (var i = 0; i < n; i++) _pt(x(i), days[i].weight, yLeft),
      ], TokenColors.chartWeight);
      _series(canvas, trend, _stroke(chartStyles[ChartLine.weight]!));
      _endDot(canvas, trend, TokenColors.chartWeight);
      _newLow(canvas, days, x, (d) => d.weightNewLow, (d) => d.weight, yLeft);
    }
    if (lines.contains(ChartLine.waist)) {
      final trend = [
        for (var i = 0; i < n; i++) _pt(x(i), days[i].waistTrend, yLeft),
      ];
      _points(canvas, [
        for (var i = 0; i < n; i++) _pt(x(i), days[i].waist, yLeft),
      ], TokenColors.chartWaist);
      _series(canvas, trend, _stroke(chartStyles[ChartLine.waist]!));
      _endDot(canvas, trend, TokenColors.chartWaist);
      _newLow(canvas, days, x, (d) => d.waistNewLow, (d) => d.waist, yLeft);
    }

    // --- Dates along the bottom, and the units.
    final dates = [for (final d in days) DateTime.parse(d.date!)];
    final labelCount = math.min(5, n);
    final spanDays = dates.last.difference(dates.first).inDays;
    final format = spanDays > 70
        ? DateFormat('MMM', 'en_AU')
        : DateFormat('d MMM', 'en_AU');
    for (var k = 0; k < labelCount; k++) {
      final i = labelCount == 1 ? 0 : (k * (n - 1) / (labelCount - 1)).round();
      _text(
        canvas,
        format.format(dates[i]),
        Offset(x(i), size.height - 8),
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
    if (kcalShown) {
      _text(
        canvas,
        labels.rightUnit,
        Offset(size.width - 2, 6),
        align: _Align.right,
        size: 9.5,
      );
    }
  }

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

enum _Align { left, right, center }
