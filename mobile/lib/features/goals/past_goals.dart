import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/stats_format.dart';
import 'goal_page_data.dart';

/// Past goals at the end of the Goals tab (FR-GOAL-22): each retired goal
/// with how it ended and its milestones, and Make it active again. Not there
/// until there's one.
class PastGoals extends ConsumerWidget {
  const PastGoals({super.key});

  static final _day = DateFormat('d MMM yyyy', 'en_AU');

  static String _date(String? text) =>
      text == null ? StatsFormat.missing : _day.format(ApiDate.parse(text));

  /// How a past goal ended, then its milestones when it had them.
  static String caption(AppLocalizations l10n, PastGoal past) {
    final goal = past.goal;
    final ended = past.reachedOn != null
        ? l10n.goalPastReached(_date(past.reachedOn))
        : goal?.status == GoalProgressStatus.done
        ? l10n.goalPastReachedNoDate
        : l10n.goalPastRetired(_date(past.retiredOn));
    final m = goal?.milestones;
    return [
      ended,
      if (m != null) l10n.goalPastMilestones(m.reached ?? 0, m.count ?? 0),
    ].join(' · ');
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final past = ref.watch(pastGoalsProvider).value?.goals ?? const [];
    if (past.isEmpty) return const SizedBox.shrink();
    return GlassCard(
      child: Column(
        key: const ValueKey('pastGoals'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.goalsPast),
          for (final item in past)
            if (item.goal case final goal?)
              Padding(
                padding: const EdgeInsets.only(top: TokenSpace.s10),
                child: Row(
                  children: [
                    Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(goal.name ?? '', style: TokenText.body),
                          Text(
                            caption(l10n, item),
                            style: TokenText.caption.copyWith(
                              color: TokenColors.textMuted,
                            ),
                          ),
                        ],
                      ),
                    ),
                    if (goal.id case final id?)
                      TextButton(
                        key: ValueKey('reactivate-$id'),
                        onPressed: () async {
                          final messenger = ScaffoldMessenger.of(context);
                          try {
                            await reactivateGoal(ref, id);
                          } on Object catch (error) {
                            messenger.showSnackBar(
                              SnackBar(
                                content: Text(
                                  ApiProblem.from(error).message(l10n),
                                ),
                              ),
                            );
                          }
                        },
                        child: Text(l10n.goalMakeActive),
                      ),
                  ],
                ),
              ),
        ],
      ),
    );
  }
}
