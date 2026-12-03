import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import 'recap_data.dart';
import 'recap_pictures.dart';

/// Today's Your week card (FR-COACH-11): for the first days of a week, a
/// small goal ring, the week's dates, the verdict and the best moment.
/// Nothing shows while it loads, if it can't, or when the last week has no
/// story. There's no notification, badge or count for it.
class RecapTodayCard extends ConsumerWidget {
  const RecapTodayCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final recap = ref.watch(weekRecapProvider('')).value;
    if (recap == null ||
        !(recap.onToday ?? false) ||
        !(recap.hasStory ?? false)) {
      return const SizedBox.shrink();
    }
    final l10n = AppLocalizations.of(context);
    final total = recap.goalsTotal ?? 0;
    final verdict = total == 0
        ? l10n.recapDaysRecorded(recap.daysWithData ?? 0)
        : l10n.recapGoalsOnTrack(recap.goalsOnTrack ?? 0, total);
    final moment = recap.moments?.firstOrNull;
    return Semantics(
      button: true,
      label: l10n.recapTodayOpen,
      child: GlassCard(
        hero: true,
        padding: EdgeInsets.zero,
        child: InkWell(
          borderRadius: BorderRadius.circular(TokenRadius.card),
          onTap: () => context.push(AppRoutes.recap(start: recap.weekStart)),
          child: Padding(
            padding: const EdgeInsets.all(TokenSpace.s18),
            child: Row(
              children: [
                RecapRing(
                  statuses: [
                    for (final g in recap.goals ?? const <RecapGoal>[])
                      g.status,
                  ],
                  size: 64,
                  stroke: 8,
                  play: false,
                ),
                const SizedBox(width: TokenSpace.s16),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      SectionLabel(
                        l10n.recapTodayLabel(
                          recapDates(recap.weekStart, recap.weekEnd),
                        ),
                      ),
                      const SizedBox(height: TokenSpace.s4),
                      Text(
                        verdict,
                        style: TokenText.title.copyWith(
                          color: TokenColors.textPrimary,
                        ),
                      ),
                      if (moment != null) ...[
                        const SizedBox(height: TokenSpace.s4),
                        Text(
                          recapMomentText(l10n, moment),
                          style: TokenText.bodyS.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                const Icon(
                  LucideIcons.chevronRight,
                  color: TokenColors.textMuted,
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

/// The Coach tab's Your week card: the last week's story, and Earlier
/// weeks beside the weekly reviews (FR-COACH-11).
class RecapCoachCard extends ConsumerWidget {
  const RecapCoachCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final recap = ref.watch(weekRecapProvider('')).value;
    // Shown once there's a week to list.
    if (!(recap?.hasStory ?? false)) return const SizedBox.shrink();
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SectionLabel(l10n.recapCoachTitle),
          const SizedBox(height: TokenSpace.s8),
          ListTile(
            contentPadding: EdgeInsets.zero,
            leading: const Icon(
              LucideIcons.sparkles,
              color: TokenColors.accentLight,
            ),
            title: Text(
              l10n.recapCoachLatest(
                recapDates(recap!.weekStart, recap.weekEnd),
              ),
              style: TokenText.body.copyWith(color: TokenColors.textPrimary),
            ),
            trailing: const Icon(
              LucideIcons.chevronRight,
              color: TokenColors.textMuted,
            ),
            onTap: () => context.push(AppRoutes.recap(start: recap.weekStart)),
          ),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: () => context.push(AppRoutes.recapWeeks),
              child: Text(l10n.recapEarlierWeeks),
            ),
          ),
        ],
      ),
    );
  }
}
