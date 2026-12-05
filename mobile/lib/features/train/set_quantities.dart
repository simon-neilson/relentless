import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import 'train_features.dart';
import 'train_format.dart';
import 'weight_units.dart';

/// A quantity a set records (FR-TRN-40), by the server's name for it.
enum SetQuantity { weight, reps, time, distance, count, number, done }

/// What [exercise]'s sets record. Weight and reps when the server says
/// nothing, or while [TrainFeatures.quantities] is off.
Set<SetQuantity> quantitiesOf(ExerciseView? exercise) => quantitiesNamed([
  for (final r in exercise?.records ?? const <ExerciseViewRecordsItem>[])
    r.value,
]);

/// What a set records, from the server's names for it, as [quantitiesOf].
Set<SetQuantity> quantitiesNamed(Iterable<String> names) {
  const weightAndReps = {SetQuantity.weight, SetQuantity.reps};
  if (!TrainFeatures.quantities) return weightAndReps;
  final found = <SetQuantity>{
    for (final r in names)
      ...SetQuantity.values.where((q) => q.name == r.toLowerCase()),
  };
  return found.isEmpty ? weightAndReps : found;
}

/// Whether the exercise's sets are weight and reps, which are suggested,
/// compared with last time and counted in volume.
bool isWeightAndReps(Set<SetQuantity> q) =>
    q.contains(SetQuantity.weight) && q.contains(SetQuantity.reps);

/// A set's figures, in a few words: "60 × 8", "0:45", "400 m · 1:35",
/// "12", "7 points", or "Done". [loadUnit] follows a weight typed in the
/// other unit from its exercise's: "65 kg × 8".
String setSummary(
  AppLocalizations l10n,
  Set<SetQuantity> q, {
  num? load,
  int? reps,
  int? seconds,
  num? meters,
  int? count,
  num? value,
  String? unit,
  String? loadUnit,
}) {
  final parts = <String>[
    if (q.contains(SetQuantity.weight) || q.contains(SetQuantity.reps))
      TrainFormat.set(load, reps, unit: loadUnit),
    if (q.contains(SetQuantity.distance)) TrainFormat.distance(meters),
    if (q.contains(SetQuantity.time))
      seconds == null ? '–' : TrainFormat.clock(Duration(seconds: seconds)),
    if (q.contains(SetQuantity.count)) count == null ? '–' : '$count',
    if (q.contains(SetQuantity.number))
      value == null ? '–' : [TrainFormat.load(value), ?unit].join(' '),
  ];
  return parts.isEmpty ? l10n.trainSetDone : parts.join(' · ');
}

/// A set's figures as [setSummary] gives them, for [exercise], from a set
/// as the API gives it: a `SetView`, its `last`, or a `LastSet`. The weight
/// shows as typed (FR-TRN-49), with its unit when that isn't the exercise's.
String figuresOf(
  AppLocalizations l10n,
  ExerciseView? exercise,
  Map<String, Object?> set,
) {
  final typed = typedOf(set);
  return setSummary(
    l10n,
    quantitiesOf(exercise),
    load: typed.amount,
    loadUnit: typed.unit == unitOf(exercise) ? null : typed.unit.symbol(l10n),
    reps: set['reps'] as int?,
    seconds: set['durationSeconds'] as int?,
    meters: set['distanceMeters'] as num?,
    count: set['count'] as int?,
    value: set['value'] as num?,
    unit: exercise?.unit,
  );
}
