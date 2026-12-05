part of 'bmr_working.dart';

// Resting burn's working: drawing helpers the charts share.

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
