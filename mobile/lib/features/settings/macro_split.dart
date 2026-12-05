/// kcal in a gram of each macro, as the server counts them (FR-TRD-17).
const kcalPerGramProtein = 4.0;
const kcalPerGramFat = 9.0;
const kcalPerGramCarbs = 4.0;

/// The macros a goal of the person's own can be set on, by stats metric.
const macroMetrics = (
  protein: 'intake.protein',
  fat: 'intake.fat',
  carbs: 'intake.carbs',
  fibre: 'intake.fibre',
);

/// How the day's calorie budget splits between protein, fat and carbs, as
/// Today's bars will use it (FR-TRD-17): a macro with a goal of its own takes
/// that goal, the others their default share, and carbs what's left.
///
/// The sums mirror the server's `CalorieBudgets.defaultMacros`, so the sheet
/// can show grams as the shares change, before they're saved.
class MacroSplit {
  const MacroSplit({
    required this.proteinShare,
    required this.fatShare,
    required this.carbsShare,
    this.proteinG,
    this.fatG,
    this.carbsG,
    this.fibreG,
    this.own = const {},
  });

  /// [budget] is the day's calorie budget, or null with none (then there
  /// are no grams). [own] holds the goals of the person's own, in grams, by
  /// stats metric. [proteinPct] and [fatPct] are whole percentages.
  factory MacroSplit.of({
    required double? budget,
    required Map<String, double> own,
    required int proteinPct,
    required int fatPct,
    required double fibrePerThousand,
  }) {
    final mine = {
      for (final m in [
        macroMetrics.protein,
        macroMetrics.fat,
        macroMetrics.carbs,
        macroMetrics.fibre,
      ])
        if (own.containsKey(m)) m,
    };
    if (budget == null || budget <= 0) {
      return MacroSplit(
        proteinShare: proteinPct / 100,
        fatShare: fatPct / 100,
        carbsShare: ((100 - proteinPct - fatPct) / 100).clamp(0, 1),
        own: mine,
      );
    }
    final protein =
        own[macroMetrics.protein] ??
        budget * proteinPct / 100 / kcalPerGramProtein;
    final fat = own[macroMetrics.fat] ?? budget * fatPct / 100 / kcalPerGramFat;
    final rest =
        (budget - protein * kcalPerGramProtein - fat * kcalPerGramFat) /
        kcalPerGramCarbs;
    final carbs = own[macroMetrics.carbs] ?? (rest < 0 ? 0.0 : rest);
    double share(double grams, double kcal) =>
        (grams * kcal / budget).clamp(0, 1);
    return MacroSplit(
      proteinShare: share(protein, kcalPerGramProtein),
      fatShare: share(fat, kcalPerGramFat),
      carbsShare: share(carbs, kcalPerGramCarbs),
      proteinG: protein,
      fatG: fat,
      carbsG: carbs,
      fibreG: own[macroMetrics.fibre] ?? budget / 1000 * fibrePerThousand,
      own: mine,
    );
  }

  /// Shares of the budget, 0 to 1, for the split bar.
  final double proteinShare;
  final double fatShare;
  final double carbsShare;

  /// Grams at the day's budget; null with no budget.
  final double? proteinG;
  final double? fatG;
  final double? carbsG;
  final double? fibreG;

  /// The metrics with a goal of the person's own.
  final Set<String> own;

  bool isOwn(String metric) => own.contains(metric);
}
