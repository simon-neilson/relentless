import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../stats/stats_format.dart';
import 'energy_budget.dart';

/// Holding steady (NFR-UX-12): someone whose energy target is a deficit of
/// zero, or whose goal is a weight to hold, isn't cutting. Today says they're
/// holding steady and how far over or under level the day is, never "a
/// deficit of 0". Only the words change: the sums and the statuses are the
/// same as for any other target (FR-TRD-07).
///
/// Holding steady when:
/// - the target deficit is zero, to the nearest kcal; or
/// - a goal holds a weight, and no target deficit says otherwise. A calorie
///   limit doesn't: it sets the budget, and the words around it say level.
bool isHoldingSteady(DayResponse day, {List<GoalProgress>? goals}) {
  final budget = EnergyBudget.of(day);
  if (budget != null && budget.basis == BudgetBasis.deficit) {
    return budget.targetDeficit.round() == 0;
  }
  return holdsWeight(goals);
}

/// Whether one of [goals] holds a weight: a measured weight goal of about a
/// figure, or between two, that's ongoing (or daily), or that's due by a date
/// but started inside its range, so it isn't a loss or a gain.
bool holdsWeight(List<GoalProgress>? goals) {
  for (final goal in goals ?? const <GoalProgress>[]) {
    final metric = goal.metric ?? '';
    if (goal.kind == GoalProgressKind.habit) continue;
    if (metric != 'weight' && !metric.startsWith('weight.')) continue;
    final target = goal.target?.toDouble();
    if (target == null) continue;
    final (low, high) = switch (goal.comparator) {
      GoalProgressComparator.equal => (target * 0.99, target * 1.01),
      GoalProgressComparator.between => (
        target,
        goal.targetHigh?.toDouble() ?? target,
      ),
      _ => (null, null),
    };
    if (low == null || high == null) continue;
    switch (goal.cadence) {
      case GoalProgressCadence.byDate:
        final start = goal.start?.toDouble();
        if (start != null && start >= low && start <= high) return true;
      case GoalProgressCadence.weekly || GoalProgressCadence.monthly:
        break;
      case _:
        return true;
    }
  }
  return false;
}

/// A day's or a week's balance against level, for someone holding steady:
/// "150 kcal over level", "320 kcal under level", or "level". Positive is a
/// surplus, as everywhere in the stats.
String levelInWords(AppLocalizations l10n, num? balance) {
  if (balance == null) return StatsFormat.missing;
  final amount = StatsFormat.whole(balance.abs());
  if (balance.round() == 0) return l10n.holdLevel;
  return balance > 0
      ? l10n.holdOverLevelAmount(amount)
      : l10n.holdUnderLevelAmount(amount);
}
