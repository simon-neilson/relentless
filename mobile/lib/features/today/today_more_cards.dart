import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/metric_tile.dart';
import '../../ui/section_label.dart';
import '../coaching/coach_data.dart';
import '../stats/stats_format.dart';
import '../train/training_providers.dart';
import '../trends/trends_data.dart';

/// The first sentence of a briefing, as plain words: headings skipped,
/// emphasis and links taken out.
String? firstSentence(String? markdown) {
  if (markdown == null) return null;
  for (final raw in markdown.split('\n')) {
    // Headings aren't sentences.
    if (raw.trimLeft().startsWith('#')) continue;
    final line = raw
        .trim()
        .replaceAll(RegExp(r'^([-*+]|\d+\.)\s*'), '')
        .replaceAllMapped(
          RegExp(r'\[([^\]]*)\]\([^)]*\)'),
          (m) => m.group(1) ?? '',
        )
        .replaceAll(RegExp(r'[*_`]'), '')
        .trim();
    if (line.isEmpty) continue;
    final end = RegExp(r'[.!?](\s|$)').firstMatch(line);
    return end == null ? line : line.substring(0, end.start + 1);
  }
  return null;
}

/// One line from the coach on Today (SPEC §7.4 coach card; app review,
/// recommendation 11): the first sentence of today's briefing once it's
/// written, or a way to the Coach tab, which writes it. Reading it here never
/// starts a briefing, so Today costs nothing.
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
    final line = switch (today) {
      null when briefingState.hasError => l10n.coachLineOpen,
      null => l10n.coachLineLoading,
      _ when alert => l10n.coachLineAlert,
      _ when ready => firstSentence(briefing?.bodyMd) ?? l10n.coachLineOpen,
      _ when today.availability != TodayBriefingAvailability.available =>
        l10n.coachLinePaused,
      _ => l10n.coachLineOpen,
    };
    return GlassCard(
      padding: EdgeInsets.zero,
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.card),
        onTap: () => context.go(AppRoutes.coach),
        child: Padding(
          padding: const EdgeInsets.all(TokenSpace.s16),
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Icon(
                alert ? LucideIcons.triangleAlert : LucideIcons.sparkles,
                size: 20,
                color: alert
                    ? TokenColors.statusWarning
                    : TokenColors.accentLight,
              ),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    SectionLabel(l10n.coachLineTitle),
                    const SizedBox(height: TokenSpace.s4),
                    Text(line, style: TokenText.body),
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

/// Last night's sleep and the day's resting heart rate, from the watch
/// (SPEC §7.4 watch metrics; app review, recommendation 11). Each opens its
/// chart in Trends.
class VitalsTiles extends ConsumerWidget {
  const VitalsTiles({super.key, required this.date});

  /// The day, as the API writes it.
  final String date;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    num? value(String metric) => ref
        .watch(
          metricStatProvider((
            metric: metric,
            window: 'range:$date..$date',
            aggregation: 'last',
          )),
        )
        .value
        ?.value;
    final sleep = value('sleep.duration');
    final resting = value('heart.resting');
    return Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Expanded(
          child: MetricTile(
            label: l10n.vitalsSleep,
            value: sleep == null ? StatsFormat.missing : hoursAndMinutes(sleep),
            note: l10n.vitalsSleepNote,
            onTap: () => context.push(AppRoutes.trendsMetric('sleep.duration')),
          ),
        ),
        const SizedBox(width: TokenSpace.s10),
        Expanded(
          child: MetricTile(
            label: l10n.vitalsResting,
            value: StatsFormat.whole(resting),
            unit: resting == null ? null : l10n.bpm,
            onTap: () => context.push(AppRoutes.trendsMetric('heart.resting')),
          ),
        ),
      ],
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
    final (title, line) = switch (next) {
      NextSession(activeWorkoutId: _?, :final name) => (
        name ?? l10n.nextSessionTitle,
        l10n.nextSessionUnderWay,
      ),
      NextSession(:final name?, :final volumeToBeat) => (
        name,
        volumeToBeat == null
            ? l10n.nextSessionReady
            : l10n.nextSessionToBeat(StatsFormat.whole(volumeToBeat)),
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
