import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// An 8 px gradient bar with a 2 px target tick (DESIGN.md §6). The bar's scale
/// leaves room past the target, so going over it shows.
class MacroBar extends StatelessWidget {
  const MacroBar({super.key, required this.value, this.target});

  final double value;

  /// Where the tick goes, or null with no target.
  final double? target;

  @override
  Widget build(BuildContext context) {
    final scale = target == null
        ? (value <= 0 ? 1.0 : value)
        : (target! * 1.2 > value ? target! * 1.2 : value);
    final fill = scale <= 0 ? 0.0 : (value / scale).clamp(0.0, 1.0);
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        return SizedBox(
          height: 16,
          child: Stack(
            clipBehavior: Clip.none,
            alignment: Alignment.centerLeft,
            children: [
              Container(
                height: 8,
                decoration: BoxDecoration(
                  color: TokenColors.surfaceTrack,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
              AnimatedContainer(
                duration: MediaQuery.of(context).disableAnimations
                    ? Duration.zero
                    : TokenMotion.slow,
                curve: TokenMotion.ease,
                width: width * fill,
                height: 8,
                decoration: BoxDecoration(
                  gradient: TokenGradients.brand,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
              if (target != null)
                Positioned(
                  left: width * (target! / scale).clamp(0.0, 1.0) - 1,
                  top: 0,
                  child: Container(
                    width: 2,
                    height: 16,
                    decoration: BoxDecoration(
                      color: TokenColors.textPrimary,
                      borderRadius: BorderRadius.circular(1),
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
