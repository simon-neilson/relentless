import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/goal_ring.dart';
import '../today/goals_card.dart';
import '../today/goals_data.dart';
import '../today/today_data.dart';

/// How a day went for the goals: how many were on track or done, of those
/// being judged. A paused goal, or one with nothing to judge yet, isn't
/// counted either way.
typedef GoalDay = ({int good, int judged});

/// [goals] on a day as the 7-day strip counts them (FR-GOAL-15).
GoalDay goalDay(List<GoalProgress> goals) {
  var good = 0;
  var judged = 0;
  for (final goal in goals) {
    switch (goal.status) {
      case GoalProgressStatus.paused ||
          GoalProgressStatus.noData ||
          GoalProgressStatus.tooEarly ||
          null:
        continue;
      default:
        judged++;
        if (goalIsGood(goal.status)) good++;
    }
  }
  return (good: good, judged: judged);
}

/// The Goals tab's 7-day strip (FR-GOAL-15, DESIGN.md §6 `GoalRing`): a
/// small ring for each of the last 7 days, today last, with a single arc for
/// the share of goals on track that day. A day still loading, or with no
/// goals judged, shows an empty ring.
class GoalWeekStrip extends ConsumerWidget {
  const GoalWeekStrip({super.key});

  static final _letter = DateFormat('E', 'en_AU');
  static final _long = DateFormat('EEEE d MMMM', 'en_AU');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final cutoff = ref.watch(cutoffHourProvider).value ?? 3;
    final today = todayAt(ref.watch(clockProvider)(), cutoff);
    final days = [
      for (var i = 6; i >= 0; i--)
        DateTime(today.year, today.month, today.day - i),
    ];
    return GlassCard(
      child: Row(
        key: const ValueKey('goalWeekStrip'),
        mainAxisAlignment: MainAxisAlignment.spaceBetween,
        children: [
          for (final day in days)
            _Day(
              day: day,
              today: day == today,
              counts: switch (ref.watch(goalsProvider(apiDate(day))).value) {
                GoalsResponse(:final goals?) => goalDay(goals),
                _ => null,
              },
              letter: _letter.format(day).characters.first,
              label: (GoalDay? c) => c == null || c.judged == 0
                  ? l10n.goalWeekDayNone(_long.format(day))
                  : l10n.goalWeekDay(_long.format(day), c.good, c.judged),
            ),
        ],
      ),
    );
  }
}

class _Day extends StatelessWidget {
  const _Day({
    required this.day,
    required this.today,
    required this.counts,
    required this.letter,
    required this.label,
  });

  final DateTime day;
  final bool today;
  final GoalDay? counts;
  final String letter;
  final String Function(GoalDay?) label;

  @override
  Widget build(BuildContext context) {
    final c = counts;
    final share = c == null || c.judged == 0 ? 0.0 : c.good / c.judged;
    return Semantics(
      label: label(c),
      excludeSemantics: true,
      child: Column(
        key: ValueKey('goalWeekDay-${apiDate(day)}'),
        mainAxisSize: MainAxisSize.min,
        children: [
          GoalRing(
            size: 32,
            stroke: 4,
            segments: [
              GoalRingSegment(progress: share, colour: TokenColors.statusGood),
            ],
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(
            letter,
            style: TokenText.caption.copyWith(
              color: today ? TokenColors.textPrimary : TokenColors.textMuted,
            ),
          ),
        ],
      ),
    );
  }
}
