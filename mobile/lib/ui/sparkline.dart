import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A small line of a figure over time (DESIGN.md §6, the Goals tab's goal
/// cards, SPEC FR-GOAL-15): the days with a figure joined in [colour], a gap
/// left where there's none, and the target as a dashed line when there is
/// one. The scale takes in the target, so it's always on the card.
class Sparkline extends StatelessWidget {
  const Sparkline({
    super.key,
    required this.values,
    required this.colour,
    this.target,
    this.height = 36,
  });

  /// One per day, oldest first; null where the day has none.
  final List<double?> values;
  final Color colour;
  final double? target;
  final double height;

  @override
  Widget build(BuildContext context) => ExcludeSemantics(
    child: SizedBox(
      height: height,
      width: double.infinity,
      child: CustomPaint(painter: _SparklinePainter(values, colour, target)),
    ),
  );
}

class _SparklinePainter extends CustomPainter {
  _SparklinePainter(this.values, this.colour, this.target);

  final List<double?> values;
  final Color colour;
  final double? target;

  @override
  void paint(Canvas canvas, Size size) {
    final known = [...values.nonNulls, ?target];
    if (known.isEmpty || values.isEmpty) return;
    var low = known.reduce((a, b) => a < b ? a : b);
    var high = known.reduce((a, b) => a > b ? a : b);
    if (high == low) {
      low -= 1;
      high += 1;
    }
    const pad = 3.0;
    double y(double v) =>
        pad + (size.height - pad * 2) * (1 - (v - low) / (high - low));
    double x(int i) => values.length == 1
        ? size.width / 2
        : size.width * i / (values.length - 1);

    if (target case final t?) {
      final dash = Paint()
        ..color = TokenColors.textTarget
        ..strokeWidth = 1;
      final at = y(t);
      for (var start = 0.0; start < size.width; start += 6) {
        canvas.drawLine(Offset(start, at), Offset(start + 3, at), dash);
      }
    }

    final line = Paint()
      ..color = colour
      ..strokeWidth = 2
      ..style = PaintingStyle.stroke
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round;
    final path = Path();
    var open = false;
    Offset? last;
    for (final (i, v) in values.indexed) {
      if (v == null) {
        open = false;
        continue;
      }
      final point = Offset(x(i), y(v));
      if (open) {
        path.lineTo(point.dx, point.dy);
      } else {
        path.moveTo(point.dx, point.dy);
        open = true;
      }
      last = point;
    }
    canvas.drawPath(path, line);
    if (last != null) canvas.drawCircle(last, 3, Paint()..color = colour);
  }

  @override
  bool shouldRepaint(_SparklinePainter old) =>
      old.values != values || old.colour != colour || old.target != target;
}
