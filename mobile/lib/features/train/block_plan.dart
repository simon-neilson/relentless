import '../../api/generated/relentless_api.dart';
import 'set_quantities.dart';
import 'weight_rules.dart';

/// One exercise in a session being built.
class PlannedExercise {
  PlannedExercise({
    this.id,
    required this.exerciseId,
    required this.name,
    required this.rule,
    required this.defaultRest,
    this.sets = 3,
    this.repMin = 8,
    this.repMax = 12,
    this.rest,
    this.startLoad,
    this.superset = false,
    this.restAfter = true,
    this.notes = '',
    this.records = const {SetQuantity.weight, SetQuantity.reps},
    this.targetSeconds,
    this.targetMeters,
    this.targetCount,
  });

  final String? id;
  final String exerciseId;
  final String name;
  final WeightRule rule;
  final int defaultRest;
  int sets;
  int repMin;
  int repMax;

  /// Null for the exercise's default.
  int? rest;

  /// Kept as they were saved, so an edit or a copy doesn't lose them.
  final num? startLoad;
  final bool superset;

  /// "Rest after each set": the default for its sets' Rest tick (FR-TRN-05).
  bool restAfter;
  final String notes;

  /// What the exercise's sets record (FR-TRN-40).
  final Set<SetQuantity> records;

  /// What each set aims for, where the exercise records a time, a distance
  /// or a count. With the sets as rounds and the rest between them, these
  /// make intervals: 1 minute on, 90 seconds off, eight times (FR-TRN-42).
  int? targetSeconds;
  num? targetMeters;
  int? targetCount;

  bool get weightAndReps => isWeightAndReps(records);

  /// The most sets: 6 of weight and reps (D19), 30 rounds otherwise.
  int get maxSets => weightAndReps ? 6 : 30;

  /// An exercise of a saved session, as [exercise] in the library has it
  /// now. A copy carries no id, so saving makes a new one.
  factory PlannedExercise.saved(
    TemplateExerciseItem e,
    ExerciseItem? exercise, {
    bool asCopy = false,
  }) => PlannedExercise(
    id: asCopy ? null : e.id,
    exerciseId: e.exerciseId!,
    name: e.exerciseName ?? '',
    rule: WeightRule.parse(e.weightRule?.value),
    defaultRest: exercise?.defaultRestSeconds ?? e.restSeconds ?? 90,
    sets: e.sets ?? 3,
    repMin: e.repMin ?? 8,
    repMax: e.repMax ?? 12,
    rest: e.restIsDefault == true ? null : e.restSeconds,
    startLoad: e.startLoad,
    superset: e.supersetWithNext ?? false,
    restAfter: e.restAfter ?? true,
    notes: e.notes ?? '',
    records: libraryRecords(exercise),
    targetSeconds: e.targetSeconds,
    targetMeters: e.targetMeters,
    targetCount: e.targetCount,
  );

  /// The same place in the session, with sets, reps and rest kept, now
  /// planned for [exercise].
  PlannedExercise withExercise(ExerciseItem exercise) => PlannedExercise(
    id: id,
    exerciseId: exercise.id!,
    name: exercise.name ?? name,
    rule: WeightRule.parse(exercise.weightRule?.value),
    defaultRest: exercise.defaultRestSeconds ?? defaultRest,
    sets: sets,
    repMin: repMin,
    repMax: repMax,
    rest: rest,
    startLoad: startLoad,
    superset: superset,
    restAfter: restAfter,
    notes: notes,
    records: libraryRecords(exercise),
    targetSeconds: libraryRecords(exercise).contains(SetQuantity.time)
        ? targetSeconds
        : null,
    targetMeters: libraryRecords(exercise).contains(SetQuantity.distance)
        ? targetMeters
        : null,
    targetCount: libraryRecords(exercise).contains(SetQuantity.count)
        ? targetCount
        : null,
  );

  /// The same exercise and settings, as a new item.
  PlannedExercise copy() => PlannedExercise(
    exerciseId: exerciseId,
    name: name,
    rule: rule,
    defaultRest: defaultRest,
    sets: sets,
    repMin: repMin,
    repMax: repMax,
    rest: rest,
    startLoad: startLoad,
    superset: superset,
    restAfter: restAfter,
    notes: notes,
    records: records,
    targetSeconds: targetSeconds,
    targetMeters: targetMeters,
    targetCount: targetCount,
  );

  Map<String, Object?> toJson() => {
    'id': ?id,
    'exerciseId': exerciseId,
    'sets': sets,
    'repMin': repMin,
    'repMax': repMax,
    'restSeconds': ?rest,
    'startLoad': ?startLoad,
    if (superset) 'supersetWithNext': true,
    if (!restAfter) 'restAfter': false,
    if (notes.isNotEmpty) 'notes': notes,
    // As saved, or as the plan gave them: a draft doesn't say what its
    // exercises record, and a clinician's plan is kept exactly.
    'targetSeconds': ?targetSeconds,
    'targetMeters': ?targetMeters,
    'targetCount': ?targetCount,
  };
}

/// What [exercise]'s sets record, from the library.
Set<SetQuantity> libraryRecords(ExerciseItem? exercise) => quantitiesNamed([
  for (final r in exercise?.records ?? const <ExerciseItemRecordsItem>[])
    r.value,
]);

/// A session in the block being built, with its exercises in order.
class PlannedSession {
  PlannedSession({
    this.id,
    required this.name,
    this.typeId,
    List<PlannedExercise>? items,
    this.setBy,
    this.setOn,
    this.reviewOn,
  }) : items = items ?? [];

  /// A saved session, with its exercises as the [library] has them now. A
  /// copy carries no ids, so saving makes new ones.
  factory PlannedSession.saved(
    SessionItem s,
    Map<String?, ExerciseItem> library, {
    bool asCopy = false,
  }) => PlannedSession(
    id: asCopy ? null : s.id,
    name: s.name ?? '',
    typeId: s.sessionTypeId,
    setBy: s.clinicianPlan?.setBy,
    setOn: s.clinicianPlan?.setOn,
    reviewOn: s.clinicianPlan?.reviewOn,
    items: [
      for (final e in s.exercises ?? const <TemplateExerciseItem>[])
        PlannedExercise.saved(e, library[e.exerciseId], asCopy: asCopy),
    ],
  );

  final String? id;
  String name;

  /// Its session type (FR-TRN-39); null for what Train always was.
  String? typeId;
  final List<PlannedExercise> items;

  /// Who set it, when it's a clinician's plan (FR-TRN-43), and the days it
  /// was set and is next reviewed, as yyyy-mm-dd.
  String? setBy;
  String? setOn;
  String? reviewOn;

  /// Said not to be a clinician's plan, so the builder stops asking.
  bool notClinician = false;

  bool get clinician => setBy != null;

  Map<String, Object?>? get planJson => setBy == null
      ? null
      : {'setBy': setBy, 'setOn': ?setOn, 'reviewOn': ?reviewOn};
}
