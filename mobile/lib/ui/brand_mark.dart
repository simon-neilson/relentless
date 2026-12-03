import 'dart:math' as math;

import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';
import 'brand_geometry.dart';

/// The Relentless mark: a monoline R, lit by the brand gradient from blue at
/// the baseline to white at the top, and its full stop in `accent.blue`.
///
/// It sits inside [BrandRing] on the splash, and the two together are the app
/// icon (DESIGN.md §9). The shape comes from [BrandGeometry], which the icon
/// generator (`tool/generate_icons.dart`) draws from too.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key, this.size = 56});

  final double size;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(size: Size.square(size), painter: _MarkPainter());
  }
}

class _MarkPainter extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final unit = size.width;
    final ink = Rect.fromLTRB(
      0,
      BrandGeometry.markInkTop * unit,
      unit,
      BrandGeometry.markInkBottom * unit,
    );
    final paint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = BrandGeometry.markStroke * unit
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round
      ..shader = const LinearGradient(
        begin: Alignment.bottomCenter,
        end: Alignment.topCenter,
        colors: TokenGradients.brandColors,
        stops: TokenGradients.brandStops,
      ).createShader(ink);

    const stem = BrandGeometry.markStemX;
    const top = BrandGeometry.markTop;
    const waist = BrandGeometry.markWaist;
    const bottom = BrandGeometry.markBottom;
    const turn = BrandGeometry.markBowlTurnX;
    // Up the stem, round the bowl and back to the stem, then the leg.
    final path = Path()
      ..moveTo(stem * unit, bottom * unit)
      ..lineTo(stem * unit, top * unit)
      ..lineTo(turn * unit, top * unit)
      ..arcToPoint(
        Offset(turn * unit, waist * unit),
        radius: const Radius.circular(BrandGeometry.markBowlRadius) * unit,
      )
      ..lineTo(stem * unit, waist * unit)
      ..moveTo(BrandGeometry.markLegStartX * unit, waist * unit)
      ..lineTo(BrandGeometry.markLegEndX * unit, bottom * unit);
    canvas
      ..drawPath(path, paint)
      ..drawCircle(
        const Offset(BrandGeometry.markStopX, BrandGeometry.markStopY) * unit,
        BrandGeometry.markStopRadius * unit,
        Paint()..color = TokenColors.accentBlue,
      );
  }

  @override
  bool shouldRepaint(_MarkPainter oldDelegate) => false;
}

/// The brand ring: a gradient arc over a faint track, starting at the top and
/// running clockwise. It stops at [TokenSplash.ringDrawEndFraction] of a full turn.
class BrandRing extends StatelessWidget {
  const BrandRing({
    super.key,
    this.size = 132,
    this.strokeWidth = 8,
    this.progress = 1,
  });

  final double size;
  final double strokeWidth;

  /// How much of the arc is drawn, from 0 to 1. The splash animates this.
  final double progress;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(
      size: Size.square(size),
      painter: BrandRingPainter(progress: progress, strokeWidth: strokeWidth),
    );
  }
}

class BrandRingPainter extends CustomPainter {
  BrandRingPainter({required this.progress, required this.strokeWidth});

  final double progress;
  final double strokeWidth;

  static const _top = -math.pi / 2;
  static const _fullArc = 2 * math.pi * TokenSplash.ringDrawEndFraction;

  @override
  void paint(Canvas canvas, Size size) {
    final rect = (Offset.zero & size).deflate(strokeWidth / 2);
    canvas.drawOval(
      rect,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = strokeWidth
        ..color = TokenColors.surfaceTrack,
    );

    final sweep = _fullArc * progress.clamp(0, 1);
    if (sweep <= 0) return;

    // The round caps poke out past the arc's ends. Spreading the gradient over
    // the caps too keeps the start cap blue instead of wrapping round to white.
    final capAngle = strokeWidth / 2 / (rect.width / 2);
    final gradient = SweepGradient(
      endAngle: _fullArc + 2 * capAngle,
      colors: TokenGradients.brandColors,
      stops: TokenGradients.brandStops,
      transform: GradientRotation(_top - capAngle),
    );
    canvas.drawArc(
      rect,
      _top,
      sweep,
      false,
      Paint()
        ..style = PaintingStyle.stroke
        ..strokeWidth = strokeWidth
        ..strokeCap = StrokeCap.round
        ..shader = gradient.createShader(rect),
    );
  }

  @override
  bool shouldRepaint(BrandRingPainter oldDelegate) =>
      oldDelegate.progress != progress ||
      oldDelegate.strokeWidth != strokeWidth;
}

/// RELENTLESS. in Space Grotesk capitals, filled with the brand gradient from
/// blue to white, and closed by a full stop in `accent.blue` (DESIGN.md §2).
///
/// The stop is a drawn dot rather than the font's full stop, so its size and
/// colour are the brand's in every font and at every size.
class Wordmark extends StatelessWidget {
  const Wordmark({super.key, this.style = TokenText.wordmark});

  /// The wordmark's text style. Its size sets the stop's size and gap.
  final TextStyle style;

  @override
  Widget build(BuildContext context) {
    const name = 'Relentless';
    final word = TokenText.wordmarkUppercase ? name.toUpperCase() : name;
    final size = style.fontSize ?? TokenText.wordmark.fontSize!;
    final stop = BrandGeometry.wordmarkStopSize * size;
    return Semantics(
      label: name,
      excludeSemantics: true,
      // Both parts sit on the alphabetic baseline: the word by its own, and
      // the stop, which has none, by its bottom edge.
      child: Text.rich(
        TextSpan(
          children: [
            WidgetSpan(
              alignment: PlaceholderAlignment.baseline,
              baseline: TextBaseline.alphabetic,
              child: ShaderMask(
                blendMode: BlendMode.srcIn,
                shaderCallback: TokenGradients.brand.createShader,
                child: Text.rich(
                  TextSpan(
                    style: style,
                    children: [
                      TextSpan(text: word.substring(0, word.length - 1)),
                      // Tracking follows every letter, the last one too. The
                      // last letter's is the gap before the stop instead.
                      TextSpan(
                        text: word.substring(word.length - 1),
                        style: TextStyle(
                          letterSpacing: BrandGeometry.wordmarkStopGap * size,
                        ),
                      ),
                    ],
                  ),
                ),
              ),
            ),
            WidgetSpan(
              alignment: PlaceholderAlignment.baseline,
              baseline: TextBaseline.alphabetic,
              child: SizedBox.square(
                dimension: stop,
                child: const DecoratedBox(
                  decoration: BoxDecoration(
                    color: TokenColors.accentBlue,
                    shape: BoxShape.circle,
                  ),
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}
