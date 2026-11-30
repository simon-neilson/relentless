import 'dart:math' as math;

import '../../api/generated/relentless_api.dart';

/// Where the day's calorie budget comes from.
enum BudgetBasis {
  /// The day's burn less a target deficit from your coach's targets.
  deficit,

  /// A daily calorie limit from your coach's targets, with no target deficit.
  intakeLimit,
}

/// How the day is going against its budget (FR-TRD-07).
enum DayBudgetStatus {
  /// Eaten no more than the budget: the target deficit, or better.
  onTrack,

  /// Over the budget, but still short of eating the whole day's burn: some
  /// deficit left, less than the target.
  behind,

  /// Over the budget by the whole target deficit or more: no deficit left.
  over,
}

/// Today's calorie budget (FR-TRD-07, SPEC §5.4):
///
/// ```
/// burn   = Estimated BMR for the whole day + active burn so far
/// budget = burn − target deficit
/// left   = budget − eaten
/// ```
///
/// Active burn grows as the day goes on, so on an open day the budget rises
/// as you move. With no target deficit, a daily calorie limit is the budget.
class EnergyBudget {
  const EnergyBudget({
    required this.burn,
    required this.targetDeficit,
    required this.budget,
    required this.eaten,
    required this.basis,
  });

  /// Estimated BMR for the whole day plus the active burn so far.
  final double burn;

  /// The deficit aimed for, in kcal (positive is a deficit). With
  /// [BudgetBasis.intakeLimit], the deficit the limit implies.
  final double targetDeficit;

  final double budget;
  final double eaten;
  final BudgetBasis basis;

  /// kcal left in the budget: negative once over it.
  double get left => budget - eaten;

  /// The deficit if nothing more is eaten today: burn − eaten.
  double get deficit => burn - eaten;

  /// How far over the budget counts as fully red: the target deficit, so red
  /// means the deficit has gone. With a limit that implies no deficit, a
  /// tenth of the burn.
  double get _scale => targetDeficit > 0 ? targetDeficit : burn * 0.1;

  /// 0 while on track, rising to 1 as being over the budget eats the whole
  /// target deficit: it runs the colour from orange to red.
  double get severity {
    if (left >= 0) return 0;
    if (_scale <= 0) return 1;
    return math.min(1, -left / _scale);
  }

  DayBudgetStatus get status => left >= 0
      ? DayBudgetStatus.onTrack
      : severity < 1
      ? DayBudgetStatus.behind
      : DayBudgetStatus.over;

  /// The day's budget, or null when there's no Estimated BMR to work from.
  /// [targets] are the day's confirmed derived targets; with neither a target
  /// deficit nor a calorie limit among them, [targetDeficit] is null and the
  /// budget is null too.
  static EnergyBudget? of(DayResponse day) {
    final burn = day.out?.toDouble();
    if (burn == null) return null;
    final eaten = (day.intake?.kcal ?? 0).toDouble();
    final deficit = targetDeficitOf(day.targets ?? const []);
    if (deficit != null) {
      return EnergyBudget(
        burn: burn,
        targetDeficit: deficit,
        budget: burn - deficit,
        eaten: eaten,
        basis: BudgetBasis.deficit,
      );
    }
    final limit = intakeLimitOf(day.targets ?? const []);
    if (limit != null) {
      return EnergyBudget(
        burn: burn,
        targetDeficit: burn - limit,
        budget: limit,
        eaten: eaten,
        basis: BudgetBasis.intakeLimit,
      );
    }
    return null;
  }

  /// The target deficit in kcal from a daily `energy.balance` target (or
  /// failing that `energy.balanceSmoothed`) that sets a ceiling on the
  /// balance: "a balance of at most −500" is a 500 kcal deficit. A target
  /// that only sets a floor (a deficit of at most so much) isn't one.
  static double? targetDeficitOf(List<TargetView> targets) {
    for (final metric in const ['energy.balance', 'energy.balanceSmoothed']) {
      for (final t in targets) {
        if (t.metric == metric &&
            t.value != null &&
            (t.comparator == 'atMost' || t.comparator == 'about')) {
          return -t.value!.toDouble();
        }
      }
    }
    return null;
  }

  /// A daily calorie limit: an `intake.kcal` target of at most, or about.
  static double? intakeLimitOf(List<TargetView> targets) {
    for (final t in targets) {
      if (t.metric == 'intake.kcal' &&
          t.value != null &&
          (t.comparator == 'atMost' || t.comparator == 'about')) {
        return t.value!.toDouble();
      }
    }
    return null;
  }
}
