import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// Your normal (DESIGN.md §6 `NormalBand`, SPEC FR-TRD-13): an 8 px track
/// with the middle half of your last 8 weeks shaded, and a dot for the day
/// shown. The dot is neutral; it takes `status.behind` only when [wrongSide]
/// says the metric has a goal and the day is on its wrong side of the band.
/// [from] and [to] set the track's scale; the band and dot are placed on it.
class NormalBand extends StatelessWidget {
  const NormalBand({
    super.key,
    required this.low,
    required this.high,
    required this.value,
    required this.from,
    required this.to,
    required this.semanticsLabel,
    this.wrongSide = false,
  });

  final double low;
  final double high;
  final double value;
  final double from;
  final double to;

  /// What screen readers hear: "56 bpm, inside your normal of 52 to 60".
  final String semanticsLabel;
  final bool wrongSide;

  static const double _track = 8;
  static const double _dot = 12;
  static const double _edge = 3;

  double _at(double v) =>
      to == from ? 0.5 : ((v - from) / (to - from)).clamp(0.0, 1.0);

  @override
  Widget build(BuildContext context) {
    final outer = _dot + _edge * 2;
    return Semantics(
      label: semanticsLabel,
      excludeSemantics: true,
      child: SizedBox(
        height: outer,
        child: LayoutBuilder(
          builder: (context, constraints) {
            final width = constraints.maxWidth;
            final left = width * _at(low);
            final right = width * _at(high);
            final dot = width * _at(value);
            return Stack(
              clipBehavior: Clip.none,
              alignment: Alignment.centerLeft,
              children: [
                Container(
                  height: _track,
                  decoration: BoxDecoration(
                    color: TokenColors.surfaceTrack,
                    borderRadius: BorderRadius.circular(_track / 2),
                  ),
                ),
                Positioned(
                  key: const ValueKey('normalBandRange'),
                  left: left,
                  width: (right - left).clamp(_track, width),
                  child: Container(
                    height: _track,
                    decoration: BoxDecoration(
                      color: TokenColors.accentLight.withValues(alpha: 0.35),
                      borderRadius: BorderRadius.circular(_track / 2),
                    ),
                  ),
                ),
                Positioned(
                  key: const ValueKey('normalBandDot'),
                  left: (dot - outer / 2).clamp(-outer / 2, width - outer / 2),
                  child: Container(
                    width: outer,
                    height: outer,
                    decoration: BoxDecoration(
                      shape: BoxShape.circle,
                      color: wrongSide
                          ? TokenColors.statusBehind
                          : TokenColors.textPrimary,
                      border: Border.all(
                        color: TokenColors.bgBase,
                        width: _edge,
                      ),
                    ),
                  ),
                ),
              ],
            );
          },
        ),
      ),
    );
  }
}
