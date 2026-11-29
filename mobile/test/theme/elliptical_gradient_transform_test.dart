import 'package:flutter/rendering.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/theme/elliptical_gradient_transform.dart';

void main() {
  const transform = EllipticalGradientTransform(
    center: Offset(0.5, -0.1),
    radiusX: 1.2,
    radiusY: 0.7,
    baseRadius: 0.5,
  );
  const bounds = Rect.fromLTWH(0, 0, 400, 800);

  Offset apply(Offset point) =>
      MatrixUtils.transformPoint(transform.transform(bounds), point);

  test('keeps the centre where it is', () {
    expect(apply(const Offset(200, -80)), const Offset(200, -80));
  });

  test('stretches the circle into an ellipse of the given radii', () {
    // The untransformed circle has radius 0.5 × the shortest side: 200.
    expect(apply(const Offset(400, -80)).dx, closeTo(200 + 1.2 * 400, 1e-9));
    expect(apply(const Offset(200, 120)).dy, closeTo(-80 + 0.7 * 800, 1e-9));
  });
}
