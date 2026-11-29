import 'package:material_ui/material_ui.dart';

import '../../theme/tokens.g.dart';

/// A front and back figure with each muscle shaded by its share of the
/// busiest muscle's weekly volume (FR-TRN-18). The shapes are schematic: one
/// rounded block per muscle, mirrored left and right.
class BodyMap extends StatelessWidget {
  const BodyMap({
    super.key,
    required this.intensity,
    required this.semanticsLabel,
  });

  /// 0 to 1 by muscle key; a muscle not listed is unshaded.
  final Map<String, double> intensity;

  /// What it shows in words, for screen readers (the list below has the detail).
  final String semanticsLabel;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      image: true,
      label: semanticsLabel,
      child: AspectRatio(
        aspectRatio: 1.25,
        child: CustomPaint(painter: _BodyPainter(intensity)),
      ),
    );
  }
}

/// Muscle blocks on a 100 × 160 figure: key, then rects as (left, top, width,
/// height), given for the figure's left side and mirrored.
const _front = <String, List<(double, double, double, double)>>{
  'front_delts': [(22, 30, 12, 10)],
  'side_delts': [(16, 32, 7, 12)],
  'upper_chest': [(35, 30, 14, 7)],
  'mid_chest': [(35, 37, 14, 8)],
  'lower_chest': [(36, 45, 13, 5)],
  'biceps': [(14, 45, 9, 18)],
  'forearms': [(10, 64, 9, 22)],
  'abs': [(41, 52, 8, 30)],
  'obliques': [(33, 54, 7, 24)],
  'quads': [(30, 92, 14, 34)],
  'adductors': [(44, 94, 5, 22)],
  'abductors': [(26, 90, 5, 18)],
  'calves': [(32, 130, 10, 22)],
};

const _back = <String, List<(double, double, double, double)>>{
  'upper_traps': [(37, 22, 12, 10)],
  'rear_delts': [(22, 30, 12, 10)],
  'side_delts': [(16, 32, 7, 12)],
  'mid_back': [(37, 33, 12, 14)],
  'lats': [(28, 40, 12, 22)],
  'lower_back': [(40, 62, 9, 16)],
  'triceps': [(14, 45, 9, 18)],
  'forearms': [(10, 64, 9, 22)],
  'glutes': [(32, 80, 17, 14)],
  'hamstrings': [(31, 96, 13, 30)],
  'calves': [(32, 130, 11, 22)],
};

class _BodyPainter extends CustomPainter {
  _BodyPainter(this.intensity);

  final Map<String, double> intensity;

  @override
  void paint(Canvas canvas, Size size) {
    final figureWidth = size.width / 2;
    final scale = (figureWidth / 100).clamp(0, size.height / 160).toDouble();
    for (final (index, figure) in [_front, _back].indexed) {
      canvas.save();
      canvas.translate(
        index * figureWidth + (figureWidth - 100 * scale) / 2,
        (size.height - 160 * scale) / 2,
      );
      canvas.scale(scale);
      _outline(canvas);
      for (final entry in figure.entries) {
        final share = (intensity[entry.key] ?? 0).clamp(0.0, 1.0);
        final paint = Paint()
          ..color = share == 0
              ? const Color(0x14FFFFFF)
              : Color.lerp(
                  const Color(0x402E6BFF),
                  TokenColors.accentLight,
                  share,
                )!;
        for (final (l, t, w, h) in entry.value) {
          for (final rect in [
            Rect.fromLTWH(l, t, w, h),
            Rect.fromLTWH(100 - l - w, t, w, h),
          ]) {
            canvas.drawRRect(
              RRect.fromRectAndRadius(rect, const Radius.circular(3)),
              paint,
            );
          }
        }
      }
      canvas.restore();
    }
  }

  void _outline(Canvas canvas) {
    final paint = Paint()
      ..style = PaintingStyle.stroke
      ..strokeWidth = 1
      ..color = const Color(0x33A0BEFF);
    canvas
      ..drawCircle(const Offset(50, 12), 9, paint)
      ..drawRRect(
        RRect.fromRectAndRadius(
          const Rect.fromLTWH(26, 24, 48, 64),
          const Radius.circular(12),
        ),
        paint,
      )
      ..drawRRect(
        RRect.fromRectAndRadius(
          const Rect.fromLTWH(28, 86, 44, 70),
          const Radius.circular(10),
        ),
        paint,
      );
  }

  @override
  bool shouldRepaint(_BodyPainter old) => old.intensity != intensity;
}
