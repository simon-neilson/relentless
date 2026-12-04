import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:markdown/markdown.dart' as md;
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../coaching/briefing_digest.dart';
import '../coaching/coach_data.dart';
import '../coaching/coach_markdown.dart';
import '../log/chat_widgets.dart' show CoachBadge;
import '../stats/stats_format.dart';
import '../train/training_providers.dart';
import '../train/weight_units.dart';

/// Today's word from the coach (SPEC §7.4 coach card, DESIGN.md §6
/// `CoachCard`): a gradient spark badge, YOUR COACH over "Today's briefing"
/// and the time it was written, then the one thing to act on in the callout
/// style, chips for the parts the briefing covers, and a link to read it.
/// Before the briefing is written it says so, and links to the Coach tab,
/// which writes it. Reading it here never starts a briefing, so Today costs
/// nothing.
class CoachLineCard extends ConsumerWidget {
  const CoachLineCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final briefingState = ref.watch(todayBriefingProvider);
    final today = briefingState.value;
    final briefing = today?.briefing;
    final ready = briefing?.status == CoachOutputStatus.ready;
    final alert = ready && (briefing?.alerts ?? const []).isNotEmpty;
    final digest = ready && !alert
        ? BriefingDigest.of(briefing?.bodyMd)
        : const BriefingDigest(headline: null, topics: []);
    final headline = digest.headline;
    final (String? note, String action) = switch (today) {
      null when briefingState.hasError => (
        l10n.coachLineUnavailable,
        l10n.coachLineGoToCoach,
      ),
      null => (l10n.coachLineLoading, l10n.coachLineGoToCoach),
      _ when alert => (l10n.coachLineAlert, l10n.coachLineReadAlert),
      _ when ready && headline != null => (null, l10n.coachLineRead),
      _ when ready => (l10n.coachLineWritten, l10n.coachLineRead),
      _ when today.availability != TodayBriefingAvailability.available => (
        l10n.coachLinePaused,
        l10n.coachLinePausedWhy,
      ),
      _ => (l10n.coachLineOpen, l10n.coachLineGoToCoach),
    };
    final finishedAt = ready ? briefing?.finishedAt : null;
    final writtenAt = finishedAt == null
        ? null
        : DateFormat('h:mm a').format(finishedAt.toLocal()).toLowerCase();

    return GlassCard(
      padding: EdgeInsets.zero,
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.card),
        onTap: () => context.go(AppRoutes.coach),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(
            TokenSpace.s18,
            TokenSpace.s16,
            TokenSpace.s18,
            TokenSpace.s4,
          ),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  alert
                      ? const CoachBadge(
                          icon: LucideIcons.triangleAlert,
                          size: 36,
                          colour: TokenColors.statusWarning,
                        )
                      : const CoachBadge(size: 36),
                  const SizedBox(width: TokenSpace.s12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        SectionLabel(
                          l10n.coachLineTitle,
                          color: alert
                              ? TokenColors.statusWarning
                              : TokenColors.textMuted,
                        ),
                        Text(
                          alert
                              ? l10n.coachLineAlertHeading
                              : l10n.coachLineHeading,
                          style: TokenText.title,
                        ),
                      ],
                    ),
                  ),
                  if (writtenAt != null)
                    Text(
                      writtenAt,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                        fontFeatures: const [FontFeature.tabularFigures()],
                      ),
                    ),
                ],
              ),
              const SizedBox(height: TokenSpace.s14),
              if (headline != null)
                _CoachFocus(headline)
              else
                Text(
                  note ?? '',
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              if (digest.topics.isNotEmpty) ...[
                const SizedBox(height: TokenSpace.s12),
                Wrap(
                  spacing: TokenSpace.s8,
                  runSpacing: TokenSpace.s8,
                  children: [
                    for (final topic in digest.topics) _TopicChip(topic),
                  ],
                ),
              ],
              const SizedBox(height: TokenSpace.s14),
              const Divider(height: 1),
              ConstrainedBox(
                constraints: const BoxConstraints(
                  minHeight: TokenLayout.minTouchTarget,
                ),
                child: Row(
                  children: [
                    Expanded(
                      child: Text(
                        action,
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                          color: alert
                              ? TokenColors.statusWarning
                              : TokenColors.accentLight,
                        ),
                      ),
                    ),
                    Icon(
                      LucideIcons.arrowRight,
                      size: 18,
                      color: alert
                          ? TokenColors.statusWarning
                          : TokenColors.accentLight,
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// The briefing's lead line in the coach's callout style (DESIGN.md §6
/// `CoachMarkdown`): `accent.blue` at 14% with a 3 px `accent.light` edge.
class _CoachFocus extends StatelessWidget {
  const _CoachFocus(this.headline);

  final List<md.Node> headline;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.fromLTRB(
        TokenSpace.s14,
        TokenSpace.s12,
        TokenSpace.s14,
        TokenSpace.s12,
      ),
      decoration: BoxDecoration(
        color: TokenColors.accentBlue.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        border: const Border(
          left: BorderSide(color: TokenColors.accentLight, width: 3),
        ),
      ),
      child: Text.rich(
        CoachMarkdown.inline(headline),
        style: TokenText.body,
        maxLines: 4,
        overflow: TextOverflow.ellipsis,
      ),
    );
  }
}

/// A part the briefing covers, such as Goals or Training.
class _TopicChip extends StatelessWidget {
  const _TopicChip(this.topic);

  final String topic;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s10,
        vertical: TokenSpace.s4,
      ),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(
          color: TokenColors.borderGlass,
          width: TokenColors.borderGlassWidth,
        ),
      ),
      child: Text(
        topic,
        style: TokenText.caption.copyWith(
          fontWeight: FontWeight.w600,
          color: TokenColors.textMuted,
        ),
      ),
    );
  }
}

/// 7.25 hours as "7 h 15 m".
String hoursAndMinutes(num hours) {
  final minutes = (hours * 60).round();
  return '${minutes ~/ 60} h ${minutes % 60} m';
}

/// The next gym session, or a way to start one (SPEC §7.4 next-session
/// card; app review, recommendation 11). Opens Train.
class NextSessionCard extends ConsumerWidget {
  const NextSessionCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final next = ref.watch(nextSessionProvider).value;
    final unit = ref.watch(gymWeightUnitProvider);
    final (title, line) = switch (next) {
      NextSession(activeWorkoutId: _?, :final name) => (
        name ?? l10n.nextSessionTitle,
        l10n.nextSessionUnderWay,
      ),
      NextSession(:final name?, :final volumeToBeat) => (
        name,
        volumeToBeat == null
            ? l10n.nextSessionReady
            : l10n.nextSessionToBeat(
                StatsFormat.whole(unit.fromKg(volumeToBeat)),
                unit.symbol(l10n),
              ),
      ),
      _ => (l10n.nextSessionTitle, l10n.nextSessionNone),
    };
    return GlassCard(
      padding: EdgeInsets.zero,
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.card),
        onTap: () => context.go(AppRoutes.train),
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s16),
          child: Row(
            children: [
              const Icon(
                LucideIcons.dumbbell,
                size: 20,
                color: TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(l10n.nextSessionLabel),
                    const SizedBox(height: TokenSpace.s4),
                    Text(title, style: TokenText.title),
                    Text(
                      line,
                      style: TokenText.bodyS.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              const Icon(
                LucideIcons.chevronRight,
                size: 18,
                color: TokenColors.textMuted,
              ),
            ],
          ),
        ),
      ),
    );
  }
}
