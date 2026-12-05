import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/glass_card.dart';
import '../../ui/screen_background.dart';
import 'recap_data.dart';
import '../../ui/slow_load_note.dart';

/// Earlier weeks (FR-COACH-11): every week with a story, newest first.
class RecapWeeksScreen extends ConsumerWidget {
  const RecapWeeksScreen({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final weeks = ref.watch(recapWeeksProvider);
    final padding = const EdgeInsets.fromLTRB(
      TokenLayout.screenPaddingX,
      TokenSpace.s12,
      TokenLayout.screenPaddingX,
      TokenSpace.s24,
    ).clearSystemBar(context);
    return Scaffold(
      backgroundColor: TokenColors.bgBase,
      appBar: AppBar(
        title: Text(l10n.recapWeeksTitle),
        backgroundColor: Colors.transparent,
      ),
      extendBodyBehindAppBar: false,
      body: ScreenBackground(
        child: switch (weeks) {
          AsyncData(:final value) when value.isEmpty => Padding(
            padding: padding,
            child: Text(
              l10n.recapWeeksNone,
              style: TokenText.body.copyWith(color: TokenColors.textMuted),
            ),
          ),
          AsyncData(:final value) => ListView.separated(
            padding: padding,
            itemCount: value.length,
            separatorBuilder: (_, _) =>
                const SizedBox(height: TokenLayout.cardGap),
            itemBuilder: (context, i) {
              final week = value[i];
              return GlassCard(
                padding: EdgeInsets.zero,
                child: ListTile(
                  leading: const Icon(
                    LucideIcons.calendarRange,
                    color: TokenColors.accentLight,
                  ),
                  title: Text(
                    recapDates(week.weekStart, week.weekEnd),
                    style: TokenText.title.copyWith(
                      color: TokenColors.textPrimary,
                    ),
                  ),
                  subtitle: Text(
                    l10n.recapWeekDays(week.daysWithData),
                    style: TokenText.bodyS.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  trailing: const Icon(
                    LucideIcons.chevronRight,
                    color: TokenColors.textMuted,
                  ),
                  onTap: () =>
                      context.push(AppRoutes.recap(start: week.weekStart)),
                ),
              );
            },
          ),
          AsyncError() => Padding(
            padding: padding,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  l10n.recapLoadError,
                  style: TokenText.body.copyWith(color: TokenColors.textMuted),
                ),
                TextButton(
                  onPressed: () => ref.invalidate(recapWeeksProvider),
                  child: Text(l10n.recapRetry),
                ),
              ],
            ),
          ),
          _ => const LoadingCentre(),
        },
      ),
    );
  }
}
