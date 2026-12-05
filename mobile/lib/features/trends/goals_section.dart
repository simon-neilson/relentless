import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../shell/goals_layout.dart';
import '../today/goals_card.dart';
import '../today/goals_data.dart';
import '../today/today_data.dart';

/// Trends' Goals section (FR-GOAL-08), above the body and energy chart: each
/// goal in priority order with its status, a strip of its last periods and
/// this one coloured by how each went, and its hit rate. A habit shows its
/// streak too. Tapping a measured goal opens its chart.
///
/// Until goals load, or if they can't, the section isn't there, so Trends
/// looks as it did.
class GoalsSection extends ConsumerWidget {
  const GoalsSection({super.key});

  /// Today's goals, or null until they load or if they can't. Trends leaves
  /// the section out unless there are some, so it adds no gap.
  static List<GoalProgress>? goalsOf(WidgetRef ref) {
    final cutoff = ref.watch(cutoffHourProvider).value ?? 3;
    final date = apiDate(todayAt(ref.watch(clockProvider)(), cutoff));
    final goals = ref.watch(goalsProvider(date)).value?.goals;
    return goals == null || goals.isEmpty ? null : goals;
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final goals = goalsOf(ref);
    if (goals == null) return const SizedBox.shrink();
    final pages = ref.watch(goalsLayoutProvider);
    return GlassCard(
      child: Column(
        key: const ValueKey('trendsGoals'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.goalsTitle),
          for (final goal in goals) ...[
            const SizedBox(height: TokenSpace.s12),
            _GoalTrend(goal: goal, openPage: pages),
          ],
        ],
      ),
    );
  }
}

/// The periods a goal's strip shows, oldest first: the 7 before, then this
/// one.
List<GoalProgressStatus> goalStrip(GoalProgress goal) => [
  for (final item in goal.history ?? const <GoalProgressHistoryItem>[])
    GoalProgressStatus.fromJson(item.value),
  ?goal.status,
];

/// How many of a goal's judged periods were on track, and of how many. An
/// open period that isn't reached yet doesn't count against it.
({int hits, int total}) goalHits(GoalProgress goal) {
  var hits = 0;
  var total = 0;
  for (final status in goalStrip(goal)) {
    switch (status) {
      case GoalProgressStatus.done || GoalProgressStatus.onTrack:
        hits++;
        total++;
      case GoalProgressStatus.behind || GoalProgressStatus.offTrack:
        total++;
      default:
        break;
    }
  }
  return (hits: hits, total: total);
}

class _GoalTrend extends StatelessWidget {
  const _GoalTrend({required this.goal, required this.openPage});

  final GoalProgress goal;

  /// Opens the goal's page rather than its metric's chart, in the Goals
  /// layout (FR-GOAL-16).
  final bool openPage;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final colour = goalStatusColour(goal.status, goal.severity);
    final status = goalStatusLabel(
      l10n,
      goal.status,
      source: goal.source,
      onDeficit: goal.onDeficit ?? false,
    );
    final (:hits, :total) = goalHits(goal);
    final hitText = switch (goal.cadence) {
      GoalProgressCadence.daily => l10n.trendsGoalsHitDays(hits, total),
      GoalProgressCadence.weekly => l10n.trendsGoalsHitWeeks(hits, total),
      _ => l10n.trendsGoalsHitPeriods(hits, total),
    };
    final streak = goal.kind == GoalProgressKind.habit && (goal.streak ?? 0) > 0
        ? l10n.trendsGoalsStreak(goal.streak!)
        : null;
    final caption = [hitText, ?streak].join(' · ');
    final name = goal.name ?? '';
    final metric = goal.metric;
    final id = goal.id;
    final VoidCallback? open = openPage && id != null
        ? () => context.push(AppRoutes.goal(id))
        : metric == null
        ? null
        : () => context.push(AppRoutes.trendsMetric(metric));

    final row = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                name,
                style: TokenText.body,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
            ),
            Text(status, style: TokenText.caption.copyWith(color: colour)),
          ],
        ),
        const SizedBox(height: TokenSpace.s8),
        Row(
          children: [
            for (final (i, period) in goalStrip(goal).indexed) ...[
              if (i > 0) const SizedBox(width: TokenSpace.s4),
              Expanded(child: _Cell(status: period)),
            ],
          ],
        ),
        const SizedBox(height: TokenSpace.s4),
        Text(
          total == 0 ? goalFigure(l10n, goal) : caption,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    );

    return Semantics(
      container: true,
      button: open != null,
      label: l10n.trendsGoalsA11y(name, status, caption),
      excludeSemantics: true,
      child: InkWell(
        key: ValueKey('trendsGoal-${goal.id}'),
        onTap: open,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: row,
        ),
      ),
    );
  }
}

/// One period in a goal's strip: filled in its status colour once judged,
/// an outline while it's open or there's nothing to go on.
class _Cell extends StatelessWidget {
  const _Cell({required this.status});

  final GoalProgressStatus status;

  @override
  Widget build(BuildContext context) {
    final judged = switch (status) {
      GoalProgressStatus.done ||
      GoalProgressStatus.onTrack ||
      GoalProgressStatus.behind ||
      GoalProgressStatus.offTrack => true,
      _ => false,
    };
    final colour = goalStatusColour(
      status,
      status == GoalProgressStatus.behind ? 0 : 1,
    );
    return Container(
      height: 10,
      decoration: BoxDecoration(
        color: judged ? colour : null,
        border: judged ? null : Border.all(color: TokenColors.borderGlass),
        borderRadius: BorderRadius.circular(3),
      ),
    );
  }
}
