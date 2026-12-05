import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/sparkline.dart';
import '../../ui/streak_chip.dart';
import '../today/goals_card.dart';
import '../today/today_data.dart';
import '../trends/trends_data.dart';

/// The days a goal card's sparkline covers (FR-GOAL-15): 4 weeks.
const sparklineDays = 28;

/// A goal's figure for each of the [days] days to [end], oldest first, from
/// its trend: the trend where it has one, as for weight, else the day's
/// figure; null on a day with neither.
List<double?> sparklineValues(TrendResponse? trend, DateTime end, int days) {
  final byDay = <String, double>{};
  for (final point in trend?.series ?? const <TrendPoint>[]) {
    final v = point.trend ?? point.value;
    if (point.date case final date? when v != null) {
      byDay[date] = v.toDouble();
    }
  }
  return [
    for (var i = days - 1; i >= 0; i--)
      byDay[apiDate(DateTime(end.year, end.month, end.day - i))],
  ];
}

/// Whether a goal is folded under the others on the Goals tab: paused, or
/// reached (FR-GOAL-15).
bool foldedGoal(GoalProgress goal) =>
    goal.status == GoalProgressStatus.paused ||
    goal.status == GoalProgressStatus.done &&
        goal.cadence == GoalProgressCadence.byDate;

/// The Goals tab's goals (FR-GOAL-15), in priority order, a card each; paused
/// and reached goals folded under them; Add a goal last. Each card opens the
/// goal's page.
class GoalCards extends StatelessWidget {
  const GoalCards({super.key, required this.goals});

  final List<GoalProgress> goals;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final shown = goals.where((g) => !foldedGoal(g)).toList();
    final folded = goals.where(foldedGoal).toList();
    return Column(
      key: const ValueKey('goalCards'),
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final (i, goal) in shown.indexed) ...[
          if (i > 0) const SizedBox(height: TokenSpace.s10),
          GoalCard(goal: goal),
        ],
        if (folded.isNotEmpty) ...[
          const SizedBox(height: TokenSpace.s10),
          GlassCard(
            padding: EdgeInsets.zero,
            child: ExpansionTile(
              key: const ValueKey('goalCardsFolded'),
              shape: const Border(),
              collapsedShape: const Border(),
              title: Text(
                l10n.goalCardsFolded(folded.length),
                style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
              ),
              childrenPadding: const EdgeInsets.fromLTRB(
                TokenSpace.s12,
                0,
                TokenSpace.s12,
                TokenSpace.s12,
              ),
              children: [
                for (final (i, goal) in folded.indexed) ...[
                  if (i > 0) const SizedBox(height: TokenSpace.s10),
                  GoalCard(goal: goal),
                ],
              ],
            ),
          ),
        ],
        const SizedBox(height: TokenSpace.s4),
        Align(
          alignment: AlignmentDirectional.centerStart,
          child: TextButton(
            key: const ValueKey('goalCardsAdd'),
            // INTEGRATION(goals-tab): a goal from your own figures
            // (FR-GOAL-14) once the phone has that screen; the coach sets
            // them until then.
            onPressed: () => context.push(AppRoutes.yourCoach),
            child: Text(l10n.goalCardsAdd),
          ),
        ),
      ],
    );
  }
}

/// One goal's card (FR-GOAL-15): the name, the figure against the target,
/// the status with its word, a 4-week sparkline with the target line, and
/// the streak once it's 3 or more.
class GoalCard extends ConsumerWidget {
  const GoalCard({super.key, required this.goal});

  final GoalProgress goal;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final colour = goalStatusColour(goal.status, goal.severity);
    final status = goalStatusLabel(
      l10n,
      goal.status,
      source: goal.source,
      onDeficit: goal.onDeficit ?? false,
    );
    final figure = goalFigure(l10n, goal);
    final metric = goal.metric;
    final measured = goal.kind != GoalProgressKind.habit && metric != null;
    final cutoff = ref.watch(cutoffHourProvider).value ?? 3;
    final today = todayAt(ref.watch(clockProvider)(), cutoff);
    final trend = measured
        ? ref
              .watch(
                metricTrendProvider((
                  metric: metric,
                  window: 'last:$sparklineDays',
                )),
              )
              .value
        : null;
    final streak = goal.streak ?? 0;
    final id = goal.id;
    return GlassCard(
      padding: EdgeInsets.zero,
      child: Semantics(
        button: id != null,
        label: [goal.name ?? '', status, figure].join(', '),
        excludeSemantics: true,
        child: InkWell(
          key: ValueKey('goalCard-${goal.id}'),
          borderRadius: BorderRadius.circular(TokenRadius.card),
          onTap: id == null ? null : () => context.push(AppRoutes.goal(id)),
          child: Padding(
            padding: const EdgeInsets.all(TokenSpace.s16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Expanded(
                      child: Text(
                        goal.name ?? '',
                        style: TokenText.body,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                    Text(
                      status,
                      style: TokenText.caption.copyWith(color: colour),
                    ),
                  ],
                ),
                const SizedBox(height: TokenSpace.s4),
                Text(
                  figure,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
                if (measured) ...[
                  const SizedBox(height: TokenSpace.s8),
                  Sparkline(
                    key: ValueKey('goalSparkline-${goal.id}'),
                    values: sparklineValues(trend, today, sparklineDays),
                    colour: colour,
                    target: goal.target?.toDouble(),
                  ),
                ],
                if (streak >= 3 &&
                    (goal.cadence == GoalProgressCadence.daily ||
                        goal.cadence == GoalProgressCadence.weekly)) ...[
                  const SizedBox(height: TokenSpace.s8),
                  StreakChip(
                    count: streak,
                    unit: goal.cadence == GoalProgressCadence.weekly
                        ? StreakUnit.weeks
                        : StreakUnit.days,
                  ),
                ],
              ],
            ),
          ),
        ),
      ),
    );
  }
}
