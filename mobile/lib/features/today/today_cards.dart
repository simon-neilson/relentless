import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../coaching/coach_data.dart';
import '../train/training_providers.dart';

/// Today's coach card (FR-TRD-01): the briefing's opening line, and the way
/// to the whole of it on the Coach tab, which also writes it on the first
/// open of the day. Nothing shows while the coach can't run; Coach says why.
class TodayCoachCard extends ConsumerWidget {
  const TodayCoachCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final today = ref.watch(todayBriefingProvider).value;
    if (today == null ||
        today.availability == TodayBriefingAvailability.aiConsentNeeded ||
        today.availability == TodayBriefingAvailability.budgetPaused) {
      return const SizedBox.shrink();
    }
    final briefing = briefingOf(today);
    final opening = briefing?.status == CoachOutputStatus.ready
        ? openingLine(briefing!.bodyMd)
        : null;
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.coachBriefingTitle),
          const SizedBox(height: TokenSpace.s8),
          Text(
            opening ?? l10n.todayCoachUnwritten,
            style: opening == null ? muted : TokenText.body,
            maxLines: 3,
            overflow: TextOverflow.ellipsis,
          ),
          Align(
            alignment: Alignment.centerRight,
            child: TextButton(
              onPressed: () => context.go(AppRoutes.coach),
              child: Text(
                opening == null ? l10n.todayCoachOpen : l10n.todayCoachRead,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// The first line of a briefing that says something: not a heading or a
/// chart, with stat and context markers taken out. Null if there's none.
@visibleForTesting
String? openingLine(String? markdown) {
  for (final line in (markdown ?? '').split('\n')) {
    final text = line
        .replaceAll(RegExp(r'\{\{[^}]*\}\}'), '')
        .replaceAll(RegExp(r'^\s*([-*>]|\d+\.)\s+'), '')
        .replaceAll(RegExp(r'[*_`]'), '')
        .replaceAll(RegExp(r'\s+'), ' ')
        .replaceAllMapped(RegExp(r' ([.,;:!?])'), (m) => m[1]!)
        .trim();
    if (text.isEmpty || line.trimLeft().startsWith('#')) continue;
    return text;
  }
  return null;
}

/// Today's next session from Train (FR-TRD-01): the one under way, or the
/// next in the block. Nothing shows without a block.
class TodayNextSessionCard extends ConsumerWidget {
  const TodayNextSessionCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final next = ref.watch(nextSessionProvider).value;
    if (next == null) return const SizedBox.shrink();
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    if (next.activeWorkoutId case final workoutId?) {
      return _card(
        label: l10n.trainUnderWay,
        body: Text(l10n.trainUnderWayBody, style: muted),
        action: l10n.trainResume,
        onTap: () => context.push(AppRoutes.trainSession(workoutId)),
      );
    }
    if (next.sessionTemplateId == null) return const SizedBox.shrink();
    return _card(
      label: l10n.trainNextSession,
      body: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            l10n.trainSessionTitle(next.name ?? '', next.weekNo ?? 1),
            style: TokenText.body,
          ),
          Text(
            l10n.trainNextDetail(
              next.blockName ?? '',
              next.exercises ?? 0,
              next.sets ?? 0,
            ),
            style: muted,
          ),
        ],
      ),
      action: l10n.tabTrain,
      onTap: () => context.go(AppRoutes.train),
    );
  }

  Widget _card({
    required String label,
    required Widget body,
    required String action,
    required VoidCallback onTap,
  }) => GlassCard(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SectionLabel(label),
        const SizedBox(height: TokenSpace.s8),
        body,
        Align(
          alignment: Alignment.centerRight,
          child: TextButton(onPressed: onTap, child: Text(action)),
        ),
      ],
    ),
  );
}
