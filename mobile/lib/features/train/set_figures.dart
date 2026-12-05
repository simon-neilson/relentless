import '../../api/generated/relentless_api.dart';
import 'live_state.dart';
import 'set_quantities.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

/// The open set's figures, ready to log: only what its exercise records
/// (FR-TRN-40), each null where it isn't recorded.
class SetFigures {
  const SetFigures({
    this.loadEntered,
    this.unit,
    this.reps,
    this.seconds,
    this.meters,
    this.count,
    this.value,
  });

  /// The figures [draft] gives for a set of [exercise], or null while one
  /// it records is missing. A time of zero is missing: the timer hasn't run.
  static SetFigures? of(ExerciseView exercise, SetDraft draft) {
    final q = quantitiesOf(exercise);
    if (q.any((k) => _missing(k, draft))) return null;
    bool has(SetQuantity k) => q.contains(k);
    final weighed = has(SetQuantity.weight);
    return SetFigures(
      // The weight in the exercise's unit, kept as typed (FR-TRN-49).
      loadEntered: weighed ? draft.load : null,
      unit: weighed ? unitOf(exercise) : null,
      reps: has(SetQuantity.reps) ? draft.reps : null,
      seconds: has(SetQuantity.time) ? draft.seconds : null,
      meters: has(SetQuantity.distance) ? draft.meters : null,
      count: has(SetQuantity.count) ? draft.count : null,
      value: has(SetQuantity.number) ? draft.value : null,
    );
  }

  static bool _missing(SetQuantity k, SetDraft d) => switch (k) {
    SetQuantity.weight => d.load == null,
    SetQuantity.reps => d.reps == null,
    SetQuantity.time => (d.seconds ?? 0) == 0,
    SetQuantity.distance => d.meters == null,
    SetQuantity.count => d.count == null,
    SetQuantity.number => d.value == null,
    SetQuantity.done => false,
  };

  /// The weight as typed, in [unit].
  final num? loadEntered;
  final WeightUnit? unit;
  final int? reps;
  final int? seconds;
  final num? meters;
  final int? count;
  final num? value;

  /// The request that logs these figures as set [setNo] of entry [entryId].
  /// [rest] is the rest taken after it, or none when its Rest tick is off;
  /// [bodyweight] goes with it when its exercise counts the body's weight.
  LogSetRequest logRequest({
    required String id,
    required ExerciseView exercise,
    required int setNo,
    required SetDraft draft,
    required int rest,
    required DateTime at,
    num? bodyweight,
    int? heartRateAvg,
    int? heartRateMax,
  }) => LogSetRequest(
    id: id,
    workoutExerciseId: exercise.id!,
    setNo: setNo,
    kind: LogSetRequestKind.fromJson(draft.kind),
    loadEntered: loadEntered,
    unit: unit == null ? null : LogSetRequestUnit.fromJson(unit!.json),
    reps: reps,
    durationSeconds: seconds,
    distanceMeters: meters,
    count: count,
    value: value,
    rpe: draft.rpe,
    completedAt: at.toUtc(),
    restOff: draft.restOff ? true : null,
    restSecondsActual: draft.restOff ? null : rest,
    bodyweightKg: _countsBodyweight(exercise, bodyweight) ? bodyweight : null,
    heartRateAvg: heartRateAvg,
    heartRateMax: heartRateMax,
  );

  static bool _countsBodyweight(ExerciseView exercise, num? bodyweight) =>
      bodyweight != null &&
      WeightRule.parse(exercise.weightRule?.value).needsBodyweight;

  /// The request that corrects a set already logged to these figures, with
  /// [draft]'s kind and effort, and [rest] when it was changed by hand.
  UpdateSetRequest updateRequest(SetDraft draft, {int? rest}) =>
      UpdateSetRequest(
        kind: UpdateSetRequestKind.fromJson(draft.kind),
        loadEntered: loadEntered,
        unit: unit == null ? null : UpdateSetRequestUnit.fromJson(unit!.json),
        reps: reps,
        durationSeconds: seconds,
        distanceMeters: meters,
        count: count,
        value: value,
        rpe: draft.rpe,
        clearRpe: draft.rpe == null ? true : null,
        restSecondsActual: rest,
      );
}
