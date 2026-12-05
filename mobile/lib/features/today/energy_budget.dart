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

/// Today's calorie budget (FR-TRD-07, SPEC §5.4), as the server worked it out
/// and sent it with the day (D74):
///
/// ```
/// burn   = Estimated BMR for the whole day + active burn so far
/// budget = burn − target deficit
/// left   = budget − eaten
/// ```
///
/// The phone shows it and never sums it, so it agrees with the web and the
/// coach. Active burn grows as the day goes on, so on an open day the budget
/// rises as you move. With no target deficit, a daily calorie limit is the
/// budget. The cases in `testdata/calorie_budget.json` pin the sums.
class EnergyBudget {
  const EnergyBudget({
    required this.burn,
    required this.targetDeficit,
    required this.budget,
    required this.eaten,
    required this.basis,
    required this.left,
    required this.deficit,
    required this.severity,
    required this.status,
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
  final double left;

  /// The deficit if nothing more is eaten today: burn − eaten.
  final double deficit;

  /// 0 while on track, rising to 1 as being over the budget eats the whole
  /// target deficit: it runs the colour from orange to red.
  final double severity;

  final DayBudgetStatus status;

  /// The day's budget as the server sent it, or null when it sent none: no
  /// Estimated BMR to work from, or neither a target deficit nor a calorie
  /// limit among the day's targets.
  static EnergyBudget? of(DayResponse day) {
    final b = day.budget;
    if (b == null || !_complete(b)) return null;
    return EnergyBudget(
      burn: b.burn!.toDouble(),
      targetDeficit: b.targetDeficit!.toDouble(),
      budget: b.budget!.toDouble(),
      eaten: b.eaten!.toDouble(),
      basis: switch (b.basis!) {
        CalorieBudgetBasis.deficit => BudgetBasis.deficit,
        CalorieBudgetBasis.intakeLimit => BudgetBasis.intakeLimit,
      },
      left: b.left!.toDouble(),
      deficit: b.deficit!.toDouble(),
      severity: b.severity!.toDouble(),
      status: switch (b.status!) {
        CalorieBudgetStatus.onTrack => DayBudgetStatus.onTrack,
        CalorieBudgetStatus.behind => DayBudgetStatus.behind,
        CalorieBudgetStatus.over => DayBudgetStatus.over,
      },
    );
  }

  /// Whether the server sent every figure the card needs.
  static bool _complete(DayResponseBudget b) => [
    b.basis,
    b.status,
    b.burn,
    b.targetDeficit,
    b.budget,
    b.eaten,
    b.left,
    b.deficit,
    b.severity,
  ].every((figure) => figure != null);
}
