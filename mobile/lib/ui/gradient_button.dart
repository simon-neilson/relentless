import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// The main action on a screen: a pill filled with the brand gradient, with
/// the `glow.action` glow (DESIGN.md §1 and §3). One per screen.
class GradientButton extends StatelessWidget {
  const GradientButton({
    super.key,
    required this.label,
    required this.onPressed,
    this.busy = false,
  });

  final String label;

  /// Null disables the button.
  final VoidCallback? onPressed;

  /// Shows a spinner instead of the label, and ignores taps.
  final bool busy;

  static const _shape = StadiumBorder();

  @override
  Widget build(BuildContext context) {
    final enabled = onPressed != null && !busy;
    return Semantics(
      button: true,
      enabled: enabled,
      child: AnimatedOpacity(
        opacity: onPressed == null ? 0.4 : 1,
        duration: TokenMotion.fast,
        child: DecoratedBox(
          decoration: ShapeDecoration(
            shape: _shape,
            gradient: TokenGradients.brand,
            shadows: enabled ? const [TokenGlow.action] : null,
          ),
          child: Material(
            type: MaterialType.transparency,
            child: InkWell(
              customBorder: _shape,
              onTap: enabled ? onPressed : null,
              child: SizedBox(
                height: 52,
                width: double.infinity,
                child: Center(
                  child: busy
                      ? const SizedBox.square(
                          dimension: 22,
                          child: CircularProgressIndicator(
                            strokeWidth: 2.5,
                            color: TokenColors.textOnGradient,
                          ),
                        )
                      : Text(
                          label,
                          style: TokenText.body.copyWith(
                            // Small text on the gradient: text.onGradient, at least 600.
                            color: TokenColors.textOnGradient,
                            fontWeight: FontWeight.w600,
                          ),
                        ),
                ),
              ),
            ),
          ),
        ),
      ),
    );
  }
}
