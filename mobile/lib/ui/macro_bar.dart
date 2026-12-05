import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A 12 px bar with a solid `accent.light` fill over an outlined track, and a
/// target marker that stands out on both (DESIGN.md §6). The track ends at the
/// target, so reaching it fills the bar; once over, the scale leaves room past
/// the value, and the part past the target is `accent.blue`.
///
/// The fill is solid, not a gradient, so its end reads clearly as the value. The
/// marker is a `text.primary` line edged in `bg.deep`, so it shows where it
/// crosses the light fill as well as where it sits on the dark track.
class MacroBar extends StatelessWidget {
  const MacroBar({super.key, required this.value, this.target});

  final double value;

  /// Where the marker goes, or null with no target.
  final double? target;

  static const double _barHeight = 12;
  static const double _markerHeight = 22;
  static const double _markerWidth = 3;

  @override
  Widget build(BuildContext context) {
    final hasTarget = target != null && target! > 0;
    // The track ends at the target, so reaching it fills the bar. Once over,
    // it runs to 110% of the value, so an overshoot reads as one past the
    // marker.
    final scale = !hasTarget
        ? (value <= 0 ? 1.0 : value)
        : (value > target! ? value * 1.1 : target!);
    final fill = (value / scale).clamp(0.0, 1.0);
    final targetAt = hasTarget ? (target! / scale).clamp(0.0, 1.0) : 1.0;
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        return SizedBox(
          height: _markerHeight,
          child: Stack(
            clipBehavior: Clip.none,
            alignment: Alignment.centerLeft,
            children: [
              Container(
                height: _barHeight,
                decoration: BoxDecoration(
                  color: TokenColors.surfaceTrack,
                  border: Border.all(
                    color: TokenColors.borderGlass,
                    width: TokenColors.borderGlassWidth,
                  ),
                  borderRadius: BorderRadius.circular(_barHeight / 2),
                ),
              ),
              AnimatedContainer(
                duration: MediaQuery.of(context).disableAnimations
                    ? Duration.zero
                    : TokenMotion.slow,
                curve: TokenMotion.ease,
                width: value <= 0 ? 0 : (width * fill).clamp(_barHeight, width),
                height: _barHeight,
                decoration: BoxDecoration(
                  color: TokenColors.accentLight,
                  borderRadius: BorderRadius.circular(_barHeight / 2),
                ),
              ),
              // Past the target, the overshoot is the deeper accent.
              if (hasTarget && fill > targetAt)
                Positioned(
                  left: width * targetAt,
                  child: Container(
                    key: const ValueKey('macroBarOver'),
                    width: width * (fill - targetAt),
                    height: _barHeight,
                    decoration: const BoxDecoration(
                      color: TokenColors.accentBlue,
                      borderRadius: BorderRadius.horizontal(
                        right: Radius.circular(_barHeight / 2),
                      ),
                    ),
                  ),
                ),
              if (hasTarget)
                Positioned(
                  left: width * targetAt - _markerWidth / 2 - 1,
                  top: 0,
                  child: Container(
                    key: const ValueKey('macroBarTarget'),
                    width: _markerWidth + 2,
                    height: _markerHeight,
                    decoration: BoxDecoration(
                      color: TokenColors.textPrimary,
                      border: Border.all(color: TokenColors.bgDeep),
                      borderRadius: BorderRadius.circular(2),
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
