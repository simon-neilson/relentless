import 'dart:ui' show ImageFilter;

import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A frosted glass card (DESIGN.md §6): `surface.glass` over an 18 px background
/// blur, with the `border.glass` hairline. The [hero] variant adds `glow.card`.
class GlassCard extends StatelessWidget {
  const GlassCard({
    super.key,
    required this.child,
    this.hero = false,
    this.padding = const EdgeInsets.all(TokenSpace.s18),
  });

  final Widget child;

  /// Adds the soft blue glow. For the one hero card on a screen only.
  final bool hero;

  final EdgeInsetsGeometry padding;

  static const _radius = BorderRadius.all(Radius.circular(TokenRadius.card));

  @override
  Widget build(BuildContext context) {
    Widget card = ClipRRect(
      borderRadius: _radius,
      child: BackdropFilter(
        filter: ImageFilter.blur(
          sigmaX: TokenColors.surfaceGlassBlur,
          sigmaY: TokenColors.surfaceGlassBlur,
        ),
        child: DecoratedBox(
          decoration: BoxDecoration(
            color: TokenColors.surfaceGlass,
            borderRadius: _radius,
            border: Border.all(
              color: TokenColors.borderGlass,
              width: TokenColors.borderGlassWidth,
            ),
          ),
          // Lets list tiles and buttons inside draw their ink on the glass.
          child: Material(
            type: MaterialType.transparency,
            child: Padding(padding: padding, child: child),
          ),
        ),
      ),
    );
    if (hero) {
      card = DecoratedBox(
        decoration: const BoxDecoration(
          borderRadius: _radius,
          boxShadow: [TokenGlow.card],
        ),
        child: card,
      );
    }
    return card;
  }
}
