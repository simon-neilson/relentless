import 'package:flutter/widgets.dart';

import '../theme/tokens.g.dart';

/// One destination in the [BottomNav].
class BottomNavItem {
  const BottomNavItem({
    required this.icon,
    required this.label,
    required this.semanticLabel,
  });

  final IconData icon;
  final String label;

  /// What a screen reader says, such as "Today, tab 1 of 5".
  final String semanticLabel;
}

/// The bottom bar (DESIGN.md §6). The active tab is `text.primary` at 600
/// weight with an 18 × 3 gradient bar under it; the others are muted.
class BottomNav extends StatelessWidget {
  const BottomNav({
    super.key,
    required this.items,
    required this.currentIndex,
    required this.onSelected,
  });

  final List<BottomNavItem> items;
  final int currentIndex;
  final ValueChanged<int> onSelected;

  @override
  Widget build(BuildContext context) {
    return DecoratedBox(
      decoration: const BoxDecoration(
        color: TokenColors.bgDeep,
        border: Border(
          top: BorderSide(
            color: TokenColors.borderGlass,
            width: TokenColors.borderGlassWidth,
          ),
        ),
      ),
      child: SafeArea(
        top: false,
        child: Padding(
          padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
          child: Row(
            children: [
              for (var i = 0; i < items.length; i++)
                Expanded(
                  child: _NavButton(
                    item: items[i],
                    active: i == currentIndex,
                    onTap: () => onSelected(i),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _NavButton extends StatelessWidget {
  const _NavButton({
    required this.item,
    required this.active,
    required this.onTap,
  });

  final BottomNavItem item;
  final bool active;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final colour = active ? TokenColors.textPrimary : TokenColors.textMuted;
    return Semantics(
      button: true,
      selected: active,
      label: item.semanticLabel,
      onTap: onTap,
      // The visible label is part of semanticLabel already.
      excludeSemantics: true,
      child: GestureDetector(
        behavior: HitTestBehavior.opaque,
        onTap: onTap,
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: Column(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(item.icon, color: colour, size: 24),
              const SizedBox(height: TokenSpace.s4),
              Text(
                item.label,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  color: colour,
                  fontWeight: active ? FontWeight.w600 : FontWeight.w400,
                ),
              ),
              const SizedBox(height: TokenSpace.s4),
              AnimatedOpacity(
                opacity: active ? 1 : 0,
                duration: TokenMotion.fast,
                curve: TokenMotion.ease,
                child: const DecoratedBox(
                  decoration: BoxDecoration(
                    gradient: TokenGradients.brand,
                    borderRadius: BorderRadius.all(Radius.circular(2)),
                  ),
                  child: SizedBox(width: 18, height: 3),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}
