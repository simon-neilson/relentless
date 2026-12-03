import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../l10n/app_localizations.dart';
import '../theme/tokens.g.dart';

/// How a goal's periods are counted for its streak.
enum StreakUnit { days, weeks }

/// A goal's streak (DESIGN.md §6 `StreakChip`): from [minimum] periods in a
/// row, a flame and "12 days" or "6 weeks". Shorter streaks show nothing.
/// The count is the goal's own periods, worked out by the server, so a
/// weekly goal isn't broken by a rest day and Events days never break it.
class StreakChip extends StatelessWidget {
  const StreakChip({super.key, required this.count, required this.unit});

  final int count;
  final StreakUnit unit;

  static const minimum = 3;

  @override
  Widget build(BuildContext context) {
    if (count < minimum) return const SizedBox.shrink();
    final l10n = AppLocalizations.of(context);
    final text = switch (unit) {
      StreakUnit.days => l10n.streakDays(count),
      StreakUnit.weeks => l10n.streakWeeks(count),
    };
    return Semantics(
      label: switch (unit) {
        StreakUnit.days => l10n.streakDaysA11y(count),
        StreakUnit.weeks => l10n.streakWeeksA11y(count),
      },
      excludeSemantics: true,
      child: Container(
        key: const ValueKey('streakChip'),
        padding: const EdgeInsets.fromLTRB(7, 2, 9, 2),
        decoration: BoxDecoration(
          color: TokenColors.accentLight.withValues(alpha: 0.12),
          borderRadius: BorderRadius.circular(TokenRadius.pill),
          border: Border.all(
            color: TokenColors.accentLight.withValues(alpha: 0.35),
          ),
        ),
        child: Row(
          mainAxisSize: MainAxisSize.min,
          children: [
            const Icon(
              LucideIcons.flame,
              size: 13,
              color: TokenColors.accentLight,
            ),
            const SizedBox(width: TokenSpace.s4),
            Text(
              text,
              style: TokenText.caption.copyWith(
                fontSize: 12,
                fontWeight: FontWeight.w700,
                color: TokenColors.accentLight,
              ),
            ),
          ],
        ),
      ),
    );
  }
}
