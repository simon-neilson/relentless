import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'body_map_paths.g.dart';

/// A front and back figure with each muscle shaded by its share of the
/// busiest muscle's weekly volume (FR-TRN-18). The figure is drawn in
/// tool/body_map.py and shared with the web: an anatomical silhouette whose
/// muscles fill from a deep translucent blue to `accent.light` as they do
/// more, with a soft glow on the busiest. A muscle key the figure doesn't
/// draw, such as one the user added, is simply not shown.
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

  /// The figures' height; they're as wide as that allows.
  static const double figureHeight = 300;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final caption = _legend.copyWith(
      fontWeight: FontWeight.w600,
      letterSpacing: 1,
    );
    return Semantics(
      container: true,
      image: true,
      label: semanticsLabel,
      child: ExcludeSemantics(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            SizedBox(
              height: figureHeight,
              child: CustomPaint(painter: BodyMapPainter(intensity)),
            ),
            const SizedBox(height: TokenSpace.s8),
            Row(
              children: [
                for (final side in [
                  l10n.trainBodyMapFront,
                  l10n.trainBodyMapBack,
                ])
                  Expanded(
                    child: Text(
                      side.toUpperCase(),
                      style: caption,
                      textAlign: TextAlign.center,
                    ),
                  ),
              ],
            ),
            const SizedBox(height: TokenSpace.s12),
            Row(
              mainAxisAlignment: MainAxisAlignment.center,
              children: [
                Text(l10n.trainBodyMapLess, style: _legend),
                const SizedBox(width: TokenSpace.s8),
                Container(
                  width: 72,
                  height: 6,
                  decoration: BoxDecoration(
                    borderRadius: BorderRadius.circular(3),
                    gradient: LinearGradient(
                      colors: [bodyMapShade(0.05), bodyMapShade(1)],
                    ),
                  ),
                ),
                const SizedBox(width: TokenSpace.s8),
                Text(l10n.trainBodyMapMore, style: _legend),
              ],
            ),
          ],
        ),
      ),
    );
  }
}

final _legend = TokenText.caption.copyWith(
  fontSize: 12,
  color: TokenColors.textMuted,
);

/// The fill for a muscle doing [share] of the busiest muscle's volume.
Color bodyMapShade(double share) => Color.lerp(
  TokenColors.accentBlue.withValues(alpha: 0.5),
  TokenColors.accentLight,
  share.clamp(0.0, 1.0),
)!;

/// The part of the 200 × 440 canvas the figure fills.
const _crop = Rect.fromLTRB(18, 4, 182, 438);

/// Paints the front and back side by side, each centred in its half.
class BodyMapPainter extends CustomPainter {
  BodyMapPainter(this.intensity);

  final Map<String, double> intensity;

  @override
  void paint(Canvas canvas, Size size) {
    final half = size.width / 2;
    final scale = [
      (half - TokenSpace.s8) / _crop.width,
      size.height / _crop.height,
    ].reduce((a, b) => a < b ? a : b);
    for (final (index, view) in [bodyMapFront, bodyMapBack].indexed) {
      canvas.save();
      canvas.translate(
        index * half + (half - _crop.width * scale) / 2,
        (size.height - _crop.height * scale) / 2,
      );
      canvas.scale(scale);
      canvas.translate(-_crop.left, -_crop.top);
      _figure(canvas, view, scale);
      canvas.restore();
    }
  }

  void _figure(Canvas canvas, BodyMapView view, double scale) {
    final outline = bodyMapPath(bodyMapOutline);
    canvas
      ..drawPath(outline, Paint()..color = TokenColors.surfaceGlass)
      ..drawPath(
        outline,
        Paint()
          ..style = PaintingStyle.stroke
          ..strokeWidth = TokenColors.borderGlassWidth / scale
          ..color = TokenColors.borderGlass,
      );
    final rest = Paint()..color = TokenColors.surfaceTrack;
    for (final d in view.neutral) {
      canvas.drawPath(bodyMapPath(d), rest);
    }
    final worked = <(Path, double)>[];
    for (final MapEntry(key: key, value: paths) in view.muscles.entries) {
      final share = (intensity[key] ?? 0).clamp(0.0, 1.0);
      final paint = share == 0 ? rest : (Paint()..color = bodyMapShade(share));
      for (final d in paths) {
        final path = bodyMapPath(d);
        canvas.drawPath(path, paint);
        if (share > 0) worked.add((path, share));
      }
    }
    // A soft glow over the worked muscles, brighter the more they did.
    for (final (path, share) in worked) {
      canvas.drawPath(
        path,
        Paint()
          ..color = TokenColors.accentLight.withValues(alpha: 0.45 * share)
          ..maskFilter = const MaskFilter.blur(BlurStyle.normal, 3),
      );
    }
  }

  @override
  bool shouldRepaint(BodyMapPainter old) => old.intensity != intensity;
}

final _paths = <String, Path>{};

/// A path from the figure's SVG data, which uses only absolute M, C and Z.
Path bodyMapPath(String d) => _paths.putIfAbsent(d, () {
  final path = Path();
  final tokens = RegExp(r'[MCZ]|-?\d*\.?\d+').allMatches(d).map((m) => m[0]!);
  final it = tokens.iterator;
  double next() {
    it.moveNext();
    return double.parse(it.current);
  }

  while (it.moveNext()) {
    switch (it.current) {
      case 'M':
        path.moveTo(next(), next());
      case 'C':
        path.cubicTo(next(), next(), next(), next(), next(), next());
      case 'Z':
        path.close();
      default:
        throw FormatException('Unexpected body map path data', d);
    }
  }
  return path;
});
