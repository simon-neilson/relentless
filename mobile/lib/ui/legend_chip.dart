import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// How a chart line is drawn, for its legend sample and the chart itself.
class LineStyle {
  const LineStyle({required this.color, required this.width, this.dash});

  final Color color;
  final double width;

  /// Dash and gap lengths, or null for a solid line.
  final (double, double)? dash;
}

/// A toggle chip with a line-style sample (DESIGN.md §6), pressed while the
/// line it names is shown.
class LegendChip extends StatelessWidget {
  const LegendChip({
    super.key,
    required this.label,
    required this.style,
    required this.on,
    required this.onChanged,
  });

  final String label;
  final LineStyle style;
  final bool on;
  final ValueChanged<bool> onChanged;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      toggled: on,
      label: label,
      excludeSemantics: true,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: () => onChanged(!on),
        // A 44 px touch target around a 30 px chip.
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: 7),
          child: AnimatedOpacity(
            opacity: on ? 1 : 0.45,
            duration: TokenMotion.fast,
            child: Container(
              height: 30,
              padding: const EdgeInsets.symmetric(horizontal: 9),
              decoration: BoxDecoration(
                color: TokenColors.surfacePill,
                borderRadius: BorderRadius.circular(TokenRadius.pill),
                border: Border.all(
                  color: TokenColors.borderGlass,
                  width: TokenColors.borderGlassWidth,
                ),
              ),
              child: Row(
                mainAxisSize: MainAxisSize.min,
                children: [
                  CustomPaint(
                    size: const Size(16, 6),
                    painter: LineSamplePainter(style),
                  ),
                  const SizedBox(width: 6),
                  Text(
                    label,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textPrimary,
                      decoration: on ? null : TextDecoration.lineThrough,
                      decorationColor: TokenColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
      ),
    );
  }
}

/// A short horizontal sample of a [LineStyle].
class LineSamplePainter extends CustomPainter {
  LineSamplePainter(this.style);

  final LineStyle style;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = style.color
      ..strokeWidth = style.width
      ..strokeCap = StrokeCap.round;
    final y = size.height / 2;
    final dash = style.dash;
    if (dash == null) {
      canvas.drawLine(Offset(1, y), Offset(size.width - 1, y), paint);
      return;
    }
    for (var x = 1.0; x < size.width - 1; x += dash.$1 + dash.$2) {
      final end = (x + dash.$1).clamp(0, size.width - 1).toDouble();
      canvas.drawLine(Offset(x, y), Offset(end, y), paint);
    }
  }

  @override
  bool shouldRepaint(LineSamplePainter old) => old.style != style;
}
