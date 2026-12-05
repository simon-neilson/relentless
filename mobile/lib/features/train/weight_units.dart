import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../profile/profile_setup.dart';
import 'train_format.dart';

/// Kilograms or pounds (SPEC FR-TRN-49, D63). The server works everything
/// out in kg; a weight typed in lb is kept as typed, with its unit, and shown
/// that way. Only figures worked out from several sets (volumes, records,
/// counted loads) are converted for showing.
enum WeightUnit {
  kg('KG'),
  lb('LB');

  const WeightUnit(this.json);

  /// As the API writes it.
  final String json;

  /// Kilograms in a pound, exactly.
  static const kgPerLb = 0.45359237;

  /// From the API's JSON or any of the generated unit enums: null, or
  /// anything else, stays null.
  static WeightUnit? from(Object? value) {
    final text = switch (value) {
      final String s => s,
      final Enum e => e.name.toUpperCase(),
      _ => null,
    };
    return switch (text) {
      'LB' => WeightUnit.lb,
      'KG' => WeightUnit.kg,
      _ => null,
    };
  }

  /// "kg" or "lb", beside a number.
  String symbol(AppLocalizations l10n) =>
      this == kg ? l10n.trainKg : l10n.trainLb;

  /// An amount in this unit, in kg.
  num toKg(num amount) => this == kg ? amount : amount * kgPerLb;

  /// A weight in kg, in this unit.
  num fromKg(num kg) => this == WeightUnit.kg ? kg : kg / kgPerLb;

  /// An amount in [unit], in this one.
  num fromUnit(num amount, WeightUnit unit) =>
      unit == this ? amount : fromKg(unit.toKg(amount));

  WeightUnit get other => this == kg ? lb : kg;
}

/// The gym-weights default from the profile: kg until it says otherwise.
final gymWeightUnitProvider = Provider.autoDispose<WeightUnit>((ref) {
  final profile = ref.watch(profileProvider).value;
  return WeightUnit.from(profile?.gymWeightUnit) ?? WeightUnit.kg;
});

/// The unit an exercise's weights are in: its own, else the gym default the
/// server worked out. Kg when the server said nothing.
WeightUnit unitOf(ExerciseView? exercise) =>
    WeightUnit.from(exercise?.weightUnit) ?? WeightUnit.kg;

/// The unit a library exercise's weights are in, as [unitOf].
WeightUnit unitOfItem(ExerciseItem? exercise) =>
    WeightUnit.from(exercise?.weightUnit) ?? WeightUnit.kg;

/// A set's weight as typed, from a set as the API gives it (a `SetView`,
/// its `last`, a `LastSet`, a history set): the amount and its unit. Sets
/// from before units were kept are kg.
({num? amount, WeightUnit unit}) typedOf(Map<String, Object?> set) => (
  amount: (set['enteredAmount'] ?? set['loadEntered']) as num?,
  unit: WeightUnit.from(set['enteredUnit']) ?? WeightUnit.kg,
);

/// A set's weight in [unit]: as typed when it was typed in [unit], else
/// converted to two places.
num? amountIn(Map<String, Object?> set, WeightUnit unit) {
  final typed = typedOf(set);
  final amount = typed.amount;
  if (amount == null || typed.unit == unit) return amount;
  return (unit.fromUnit(amount, typed.unit) * 100).round() / 100;
}

/// A load worked out in kg, as a number in [unit]: as it is in kg, to the
/// nearest 0.5 in lb.
num? loadIn(num? kg, WeightUnit unit) {
  if (kg == null || unit == WeightUnit.kg) return kg;
  return (unit.fromKg(kg) * 2).round() / 2;
}

/// How weights read beside their unit.
abstract final class WeightFormat {
  /// A load worked out in kg, in [unit]: as it is in kg, to the nearest 0.5
  /// in lb ("143.5"). A load typed in [unit] shows as typed, so this is only
  /// for figures worked out from sets.
  static String load(num? kg, WeightUnit unit) =>
      TrainFormat.load(loadIn(kg, unit));

  /// A volume worked out in kg, in [unit], to a whole number: "4,321".
  static String volume(num? kg, WeightUnit unit) =>
      kg == null ? '–' : TrainFormat.volume(unit.fromKg(kg));

  /// A signed change in volume, in [unit]: "+98".
  static String volumeChange(num kg, WeightUnit unit) =>
      TrainFormat.volumeChange(unit.fromKg(kg));

  /// A set's weight as typed: [amount] in [typedIn]. Shown where weights are
  /// in [unit] it's the number alone; in the other unit it carries its own,
  /// "65 kg".
  static String typed(
    num? amount,
    WeightUnit? typedIn,
    WeightUnit unit,
    AppLocalizations l10n,
  ) {
    final figure = TrainFormat.load(amount);
    if (amount == null || typedIn == null || typedIn == unit) return figure;
    return '$figure ${typedIn.symbol(l10n)}';
  }
}
