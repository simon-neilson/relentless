import 'package:material_ui/material_ui.dart';

import '../theme/tokens.g.dart';

/// A pill group (DESIGN.md §6). The active segment has the gradient fill with
/// `text.onGradient`, at 600 weight or more.
class Segmented<T> extends StatelessWidget {
  const Segmented({
    super.key,
    required this.segments,
    required this.selected,
    required this.onSelected,
    required this.semanticLabel,
  });

  /// Each value with its label.
  final List<(T, String)> segments;
  final T selected;
  final ValueChanged<T> onSelected;

  /// What the group chooses, such as "Period".
  final String semanticLabel;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      container: true,
      label: semanticLabel,
      child: Container(
        padding: const EdgeInsets.all(3),
        decoration: BoxDecoration(
          color: TokenColors.surfacePill,
          borderRadius: BorderRadius.circular(TokenRadius.pill),
          border: Border.all(
            color: TokenColors.borderGlass,
            width: TokenColors.borderGlassWidth,
          ),
        ),
        child: Row(
          children: [
            for (final (value, label) in segments)
              Expanded(
                child: Semantics(
                  button: true,
                  selected: value == selected,
                  child: GestureDetector(
                    behavior: HitTestBehavior.opaque,
                    onTap: () => onSelected(value),
                    child: AnimatedContainer(
                      duration: TokenMotion.fast,
                      height: 38,
                      alignment: Alignment.center,
                      decoration: BoxDecoration(
                        gradient: value == selected
                            ? TokenGradients.brand
                            : null,
                        borderRadius: BorderRadius.circular(TokenRadius.pill),
                      ),
                      child: Text(
                        label,
                        style: TokenText.caption.copyWith(
                          fontWeight: value == selected
                              ? FontWeight.w700
                              : FontWeight.w600,
                          color: value == selected
                              ? TokenColors.textOnGradient
                              : TokenColors.textMuted,
                        ),
                      ),
                    ),
                  ),
                ),
              ),
          ],
        ),
      ),
    );
  }
}
