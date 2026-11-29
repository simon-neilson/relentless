import 'package:flutter/rendering.dart';

/// Stretches a circular [RadialGradient] into an ellipse, like CSS
/// `radial-gradient(<radiusX> <radiusY> at <center>, ...)`.
///
/// Flutter's radial gradients are circles sized by the shortest side of the box.
/// This scales that circle about [center] so it is [radiusX] of the box's width
/// across and [radiusY] of its height tall. The gradient must use the same
/// [center] (as an [Alignment]) and [baseRadius] as its `radius`.
class EllipticalGradientTransform extends GradientTransform {
  const EllipticalGradientTransform({
    required this.center,
    required this.radiusX,
    required this.radiusY,
    required this.baseRadius,
  });

  /// The centre as fractions of the box: (0, 0) is the top left, (1, 1) the bottom right.
  final Offset center;

  /// The horizontal radius as a fraction of the box's width.
  final double radiusX;

  /// The vertical radius as a fraction of the box's height.
  final double radiusY;

  /// The gradient's own `radius`, as a fraction of the box's shortest side.
  final double baseRadius;

  @override
  Matrix4 transform(Rect bounds, {TextDirection? textDirection}) {
    final origin = Offset(
      bounds.left + center.dx * bounds.width,
      bounds.top + center.dy * bounds.height,
    );
    final circleRadius = baseRadius * bounds.shortestSide;
    return Matrix4.translationValues(origin.dx, origin.dy, 0)
      ..multiply(
        Matrix4.diagonal3Values(
          radiusX * bounds.width / circleRadius,
          radiusY * bounds.height / circleRadius,
          1,
        ),
      )
      ..multiply(Matrix4.translationValues(-origin.dx, -origin.dy, 0));
  }
}
