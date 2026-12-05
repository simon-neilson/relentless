import 'dart:ui' show ImageFilter;

import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A glass card (DESIGN.md §6): `surface.glass` with the `border.glass`
/// hairline. The [hero] variant adds `glow.card`.
///
/// Cards sit on the plain screen background, where a live blur shows nothing
/// but costs a GPU pass a frame, so it's off unless [blur] asks for it: for a
/// card that floats over other content (DESIGN.md §3, "Depth").
class GlassCard extends StatelessWidget {
  const GlassCard({
    super.key,
    required this.child,
    this.hero = false,
    this.padding = const EdgeInsets.all(TokenSpace.s18),
    this.blur = false,
    this.tint = false,
  });

  final Widget child;

  /// Adds the soft blue glow. For the one hero card on a screen only.
  final bool hero;

  final EdgeInsetsGeometry padding;

  /// Blurs what's behind the card, for one that floats over other content.
  final bool blur;

  /// Tints the glass from `accent.blue` at 20% down to glass, with a brighter
  /// edge, for the one hero on Today (DESIGN.md §6 `GoalHero`).
  final bool tint;

  static const _radius = BorderRadius.all(Radius.circular(TokenRadius.card));

  @override
  Widget build(BuildContext context) {
    final glass = DecoratedBox(
      decoration: BoxDecoration(
        color: tint ? null : TokenColors.surfaceGlass,
        gradient: tint
            ? LinearGradient(
                begin: Alignment.topLeft,
                end: Alignment.bottomRight,
                colors: [
                  TokenColors.accentBlue.withValues(alpha: 0.20),
                  TokenColors.surfaceGlass,
                ],
                stops: const [0, 0.55],
              )
            : null,
        borderRadius: _radius,
        border: Border.all(
          color: tint
              ? TokenColors.accentLight.withValues(alpha: 0.30)
              : TokenColors.borderGlass,
          width: TokenColors.borderGlassWidth,
        ),
      ),
      // Lets list tiles and buttons inside draw their ink on the glass.
      child: Material(
        type: MaterialType.transparency,
        borderRadius: _radius,
        clipBehavior: Clip.antiAlias,
        child: Padding(padding: padding, child: child),
      ),
    );
    Widget card = blur
        ? ClipRRect(
            borderRadius: _radius,
            child: BackdropFilter(
              filter: ImageFilter.blur(
                sigmaX: TokenColors.surfaceGlassBlur,
                sigmaY: TokenColors.surfaceGlassBlur,
              ),
              child: glass,
            ),
          )
        : glass;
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
