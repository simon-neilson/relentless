import 'dart:math' as math;

import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';
import 'gradient_text.dart';

/// The energy-balance ring (DESIGN.md §6): a 150 px ring with a 12 px gradient
/// arc over the track, and the balance in Display XL gradient text inside.
///
/// The arc animates from its previous value, never from zero after the first
/// draw (DESIGN.md §4). Tapping it opens Show the working.
class EnergyRing extends StatelessWidget {
  const EnergyRing({
    super.key,
    required this.fraction,
    required this.value,
    required this.caption,
    required this.semanticLabel,
    this.onTap,
  });

  /// How much of the ring is filled, 0 to 1.
  final double fraction;

  /// The balance as shown, such as "−1,052".
  final String value;

  /// Under the value, such as "kcal balance".
  final String caption;

  final String semanticLabel;
  final VoidCallback? onTap;

  static const double size = 150;
  static const double stroke = 12;

  @override
  Widget build(BuildContext context) {
    final reduceMotion = MediaQuery.of(context).disableAnimations;
    return Semantics(
      button: onTap != null,
      label: semanticLabel,
      onTap: onTap,
      excludeSemantics: true,
      child: GestureDetector(
        onTap: onTap,
        child: SizedBox.square(
          dimension: size,
          child: TweenAnimationBuilder<double>(
            tween: Tween(end: fraction.clamp(0, 1)),
            duration: reduceMotion ? Duration.zero : TokenMotion.slow,
            curve: TokenMotion.ease,
            builder: (context, animated, _) => CustomPaint(
              painter: _RingPainter(animated),
              child: Center(
                child: Column(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    FittedBox(
                      child: GradientText(value, style: TokenText.displayXL),
                    ),
                    Text(
                      caption,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}

class _RingPainter extends CustomPainter {
  _RingPainter(this.fraction);

  final double fraction;

  @override
  void paint(Canvas canvas, Size size) {
    const inset = EnergyRing.stroke / 2;
    final rect = Offset.zero & size;
    final arc = rect.deflate(inset);
    canvas.drawArc(
      arc,
      0,
      2 * math.pi,
      false,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = EnergyRing.stroke
        ..color = TokenColors.surfaceTrack,
    );
    if (fraction <= 0) return;
    // Diagonal, as DESIGN.md §1 asks of the ring.
    final gradient = const LinearGradient(
      begin: Alignment.topLeft,
      end: Alignment.bottomRight,
      colors: TokenGradients.brandColors,
      stops: TokenGradients.brandStops,
    ).createShader(rect);
    canvas.drawArc(
      arc,
      -math.pi / 2,
      2 * math.pi * fraction,
      false,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = EnergyRing.stroke
        ..strokeCap = StrokeCap.round
        ..shader = gradient,
    );
  }

  @override
  bool shouldRepaint(_RingPainter old) => old.fraction != fraction;
}
