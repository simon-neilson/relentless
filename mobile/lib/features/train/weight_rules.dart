import '../../l10n/app_localizations.dart';

/// The six weight rules (FR-TRN-22), as the API names them.
enum WeightRule {
  asShown('AS_SHOWN'),
  dumbbellPair('DUMBBELL_PAIR'),
  eachSide('EACH_SIDE'),
  bodyweightMinus('BODYWEIGHT_MINUS'),
  bodyweightPlus('BODYWEIGHT_PLUS'),
  basePlus('BASE_PLUS');

  const WeightRule(this.value);

  final String value;

  static WeightRule parse(String? value) =>
      values.firstWhere((r) => r.value == value, orElse: () => asShown);

  bool get needsBodyweight => this == bodyweightMinus || this == bodyweightPlus;

  /// The counted load for what you enter (SPEC §5.6). Null when a bodyweight
  /// or base it needs is missing. Never negative.
  double? counted(num entered, {num? bodyweight, num? base}) {
    final double load = switch (this) {
      asShown => entered.toDouble(),
      dumbbellPair || eachSide => entered * 2.0,
      bodyweightMinus when bodyweight != null =>
        bodyweight - entered.toDouble(),
      bodyweightPlus when bodyweight != null => bodyweight + entered.toDouble(),
      basePlus when base != null => base + entered.toDouble(),
      _ => double.nan,
    };
    if (load.isNaN) return null;
    return load < 0 ? 0 : load;
  }

  /// Whether the counted load differs from what you enter, so it's worth
  /// showing beside it ("counts 120 kg").
  bool get countsDifferently => this != asShown;

  /// The rule's name (FR-TRN-22).
  String title(AppLocalizations l10n) => switch (this) {
    asShown => l10n.trainRuleAsShown,
    dumbbellPair => l10n.trainRuleDumbbellPair,
    eachSide => l10n.trainRuleEachSide,
    bodyweightMinus => l10n.trainRuleBodyweightMinus,
    bodyweightPlus => l10n.trainRuleBodyweightPlus,
    basePlus => l10n.trainRuleBasePlus,
  };

  /// What you enter, in a few words.
  String explain(AppLocalizations l10n) => switch (this) {
    asShown => l10n.trainRuleAsShownHint,
    dumbbellPair => l10n.trainRuleDumbbellPairHint,
    eachSide => l10n.trainRuleEachSideHint,
    bodyweightMinus => l10n.trainRuleBodyweightMinusHint,
    bodyweightPlus => l10n.trainRuleBodyweightPlusHint,
    basePlus => l10n.trainRuleBasePlusHint,
  };

  /// The unit under the stepper's number, with the weight's [symbol]:
  /// "kg · as shown", "lb each side".
  String unit(AppLocalizations l10n, String symbol) => switch (this) {
    asShown => l10n.trainUnitAsShown(symbol),
    dumbbellPair => l10n.trainUnitEach(symbol),
    eachSide => l10n.trainUnitEachSide(symbol),
    bodyweightMinus => l10n.trainUnitAssist(symbol),
    bodyweightPlus => l10n.trainUnitAdded(symbol),
    basePlus => l10n.trainUnitAdded(symbol),
  };
}
