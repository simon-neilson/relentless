import 'dart:math' as math;

import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';
import 'gradient_text.dart';

/// The Relentless mark: two rising chevrons, lit by the brand gradient from
/// blue at the bottom to white at the top.
///
/// A placeholder until the app icon is designed (DESIGN.md §8). The launcher
/// icon (`android/app/src/main/res/drawable/ic_launcher_foreground.xml`) draws
/// the same shapes.
class BrandMark extends StatelessWidget {
  const BrandMark({super.key, this.size = 56});

  final double size;

  @override
  Widget build(BuildContext context) {
    return CustomPaint(size: Size.square(size), painter: _ChevronsPainter());
  }
}

class _ChevronsPainter extends CustomPainter {
  // In a unit square. The launcher icon uses the same points.
  static const _upper = [
    Offset(0.22, 0.50),
    Offset(0.50, 0.24),
    Offset(0.78, 0.50),
  ];
  static const _lower = [
    Offset(0.22, 0.76),
    Offset(0.50, 0.50),
    Offset(0.78, 0.76),
  ];
  static const _strokeFraction = 0.13;

  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = size.width * _strokeFraction
      ..strokeCap = StrokeCap.round
      ..strokeJoin = StrokeJoin.round
      ..shader = const LinearGradient(
        begin: Alignment.bottomCenter,
        end: Alignment.topCenter,
        colors: TokenGradients.brandColors,
        stops: TokenGradients.brandStops,
      ).createShader(Offset.zero & size);

    for (final points in [_upper, _lower]) {
      final path = Path()
        ..moveTo(points[0].dx * size.width, points[0].dy * size.height);
      for (final point in points.skip(1)) {
        path.lineTo(point.dx * size.width, point.dy * size.height);
      }
      canvas.drawPath(path, paint);
    }
  }

  @override
  bool shouldRepaint(_ChevronsPainter oldDelegate) => false;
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

/// RELENTLESS in Space Grotesk capitals, filled with the brand gradient.
class Wordmark extends StatelessWidget {
  const Wordmark({super.key});

  @override
  Widget build(BuildContext context) {
    const name = 'Relentless';
    // Letter spacing also follows the last letter. Matching it on the left
    // keeps the word optically centred.
    return Padding(
      padding: EdgeInsets.only(left: TokenText.wordmark.letterSpacing ?? 0),
      child: GradientText(
        TokenText.wordmarkUppercase ? name.toUpperCase() : name,
        style: TokenText.wordmark,
      ),
    );
  }
}
