import 'dart:typed_data';

import 'package:flutter/widgets.dart';

import '../../api/generated/relentless_api.dart';
import '../../theme/tokens.g.dart';
import 'body_photos_data.dart';

/// Where the outline puts the head's top and the soles, as shares of the
/// camera's height: room above and below, so the whole body stays in frame.
const _headTop = 0.07;
const _soles = 0.93;

/// The pose's outline over the camera (DESIGN.md, Log → Body photos): a
/// dashed `accent.light` figure to stand inside. Front and back: arms held a
/// little away from the body, feet hip-width apart. Side: hands on the head,
/// so the arms stay clear of the waist.
class PoseOutline extends CustomPainter {
  const PoseOutline(this.pose);

  final BodyPose pose;

  @override
  void paint(Canvas canvas, Size size) {
    final h = size.height * (_soles - _headTop);
    final top = size.height * _headTop;
    final cx = size.width / 2;
    Offset at(double x, double y) => Offset(cx + x * h, top + y * h);

    final paint = Paint()
      ..color = TokenColors.accentLight.withValues(alpha: 0.9)
      ..style = PaintingStyle.stroke
      ..strokeWidth = 2.5
      ..strokeJoin = StrokeJoin.round;

    final head = pose.facing
        ? Rect.fromCenter(
            center: at(0, 0.065),
            width: 0.1 * h,
            height: 0.13 * h,
          )
        : Rect.fromCenter(
            center: at(0.01, 0.065),
            width: 0.11 * h,
            height: 0.13 * h,
          );
    _dashed(canvas, Path()..addOval(head), paint);
    final body = Path()
      ..addPolygon([
        for (final (x, y) in pose.facing ? _front : _side) at(x, y),
      ], true);
    _dashed(canvas, body, paint);
  }

  /// Half the front figure, from the neck down the right side to the
  /// crotch; it's mirrored for the left.
  static const _frontHalf = [
    (0.025, 0.12),
    (0.03, 0.15),
    (0.12, 0.185),
    (0.145, 0.21),
    (0.20, 0.34),
    (0.245, 0.47),
    (0.25, 0.52),
    (0.225, 0.53),
    (0.205, 0.46),
    (0.165, 0.34),
    (0.115, 0.26),
    (0.09, 0.36),
    (0.085, 0.40),
    (0.10, 0.48),
    (0.11, 0.54),
    (0.10, 0.66),
    (0.085, 0.78),
    (0.075, 0.94),
    (0.11, 0.995),
    (0.04, 1.0),
    (0.035, 0.94),
    (0.03, 0.78),
    (0.025, 0.62),
    (0.0, 0.575),
  ];

  static final _front = [
    ..._frontHalf,
    for (final (x, y) in _frontHalf.reversed.skip(1)) (-x, y),
  ];

  /// Facing right: the front edge down, then the back edge up, with the
  /// elbows raised to the hands on the head.
  static const _side = [
    (0.03, 0.12),
    (0.06, 0.17),
    (0.10, 0.14),
    (0.12, 0.06),
    (0.07, 0.02),
    (0.06, 0.05),
    (0.08, 0.12),
    (0.06, 0.20),
    (0.07, 0.27),
    (0.055, 0.40),
    (0.06, 0.50),
    (0.055, 0.62),
    (0.04, 0.74),
    (0.035, 0.95),
    (0.10, 1.0),
    (-0.04, 1.0),
    (-0.045, 0.80),
    (-0.035, 0.74),
    (-0.06, 0.60),
    (-0.085, 0.52),
    (-0.05, 0.40),
    (-0.07, 0.25),
    (-0.06, 0.17),
    (-0.08, 0.12),
    (-0.06, 0.05),
    (-0.035, 0.12),
  ];

  static void _dashed(Canvas canvas, Path path, Paint paint) {
    const dash = 10.0;
    const gap = 7.0;
    for (final metric in path.computeMetrics()) {
      var distance = 0.0;
      while (distance < metric.length) {
        canvas.drawPath(metric.extractPath(distance, distance + dash), paint);
        distance += dash + gap;
      }
    }
  }

  @override
  bool shouldRepaint(PoseOutline oldDelegate) => oldDelegate.pose != pose;
}

/// The last processed photo of the pose, faint, where the body was in that
/// photo's frame (FR-PHOTO-02), so the same distance and place can be lined
/// up. The processed image is mapped back with the inverse of its frame.
class GhostPhoto extends StatelessWidget {
  const GhostPhoto({super.key, required this.png, required this.frame});

  final Uint8List png;
  final BodyPhotoViewFrame frame;

  /// The ghost's opacity (DESIGN.md: 28 %).
  static const opacity = 0.28;

  @override
  Widget build(BuildContext context) {
    return LayoutBuilder(
      builder: (context, box) {
        final matrix = ghostMatrix(frame, box.biggest);
        if (matrix == null) return const SizedBox.shrink();
        return ClipRect(
          child: Stack(
            children: [
              Positioned(
                left: 0,
                top: 0,
                width: (frame.width ?? 720).toDouble(),
                height: (frame.height ?? 960).toDouble(),
                child: Transform(
                  transform: matrix,
                  child: Opacity(
                    opacity: opacity,
                    child: ColorFiltered(
                      colorFilter: const ColorFilter.mode(
                        TokenColors.accentLight,
                        BlendMode.modulate,
                      ),
                      child: Image.memory(
                        png,
                        fit: BoxFit.fill,
                        gaplessPlayback: true,
                        filterQuality: FilterQuality.medium,
                      ),
                    ),
                  ),
                ),
              ),
            ],
          ),
        );
      },
    );
  }
}

/// Maps the processed image onto a preview of [size] showing the whole
/// original frame: the inverse of the frame's transform, then the original
/// scaled to the preview. Null when the frame can't be inverted.
Matrix4? ghostMatrix(BodyPhotoViewFrame frame, Size size) {
  final a = (frame.a ?? 1).toDouble();
  final b = (frame.b ?? 0).toDouble();
  final c = (frame.c ?? 0).toDouble();
  final d = (frame.d ?? 0).toDouble();
  final e = (frame.e ?? 1).toDouble();
  final f = (frame.f ?? 0).toDouble();
  final det = a * e - b * d;
  final sw = (frame.sourceWidth ?? 0).toDouble();
  final sh = (frame.sourceHeight ?? 0).toDouble();
  if (det.abs() < 1e-12 || sw <= 0 || sh <= 0) return null;
  // Processed (x', y') to original (x, y).
  final ia = e / det;
  final ib = -b / det;
  final ic = (b * f - e * c) / det;
  final id = -d / det;
  final ie = a / det;
  final iF = (d * c - a * f) / det;
  final sx = size.width / sw;
  final sy = size.height / sh;
  // Column-major: x = sx·(ia·x' + ib·y' + ic), y = sy·(id·x' + ie·y' + iF).
  return Matrix4(
    sx * ia,
    sy * id,
    0,
    0, //
    sx * ib,
    sy * ie,
    0,
    0, //
    0,
    0,
    1,
    0, //
    sx * ic,
    sy * iF,
    0,
    1, //
  );
}
