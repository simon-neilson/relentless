import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';

/// Something new on a goal on the shown day (FR-TRD-15), in the order they
/// come first.
enum GoalChange { reached, milestone, slipped, backOnTrack }

bool _good(GoalProgressStatus? s) =>
    s == GoalProgressStatus.done || s == GoalProgressStatus.onTrack;

bool _bad(GoalProgressStatus? s) =>
    s == GoalProgressStatus.behind || s == GoalProgressStatus.offTrack;

/// What's new on the goal on [date], against its period before; null for
/// nothing.
// INTEGRATION(what-changed): a new low or high on the day (FR-TRD-04), once
// the goals API says so per goal.
GoalChange? goalChange(GoalProgress goal, String date) {
  final history = goal.history ?? const <GoalProgressHistoryItem>[];
  final before = history.isEmpty
      ? null
      : GoalProgressStatus.fromJson(history.last.value);
  final status = goal.status;
  if (status == GoalProgressStatus.done && before != GoalProgressStatus.done) {
    return GoalChange.reached;
  }
  final milestones = goal.milestones?.items ?? const <GoalMilestone>[];
  if (milestones.any((m) => m.reachedOn == date && !(m.last ?? false))) {
    return GoalChange.milestone;
  }
  if (_bad(status) && _good(before)) return GoalChange.slipped;
  if (_good(status) && _bad(before)) return GoalChange.backOnTrack;
  return null;
}

/// The goals with something new first, in [GoalChange]'s order, and the
/// rest in their priority order (FR-TRD-15).
List<GoalProgress> changedFirstOf(List<GoalProgress> goals, String date) {
  final changed =
      [
        for (final (i, goal) in goals.indexed)
          if (goalChange(goal, date) case final change?) (i, change, goal),
      ]..sort((a, b) {
        final byChange = a.$2.index.compareTo(b.$2.index);
        return byChange != 0 ? byChange : a.$1.compareTo(b.$1);
      });
  final moved = {for (final (_, _, goal) in changed) goal};
  return [
    for (final (_, _, goal) in changed) goal,
    for (final goal in goals)
      if (!moved.contains(goal)) goal,
  ];
}

String goalChangeLabel(AppLocalizations l10n, GoalChange change) =>
    switch (change) {
      GoalChange.reached => l10n.goalChangeReached,
      GoalChange.milestone => l10n.goalChangeMilestone,
      GoalChange.slipped => l10n.goalChangeSlipped,
      GoalChange.backOnTrack => l10n.goalChangeBack,
    };
