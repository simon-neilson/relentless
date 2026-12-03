/// One set still to do, as changed by hand ahead of doing it (FR-TRN-08):
/// each figure null where it was left alone.
class PlannedSet {
  const PlannedSet({
    this.load,
    this.reps,
    this.meters,
    this.count,
    this.value,
    this.rest,
  });

  factory PlannedSet.fromJson(Map<String, Object?> json) => PlannedSet(
    load: json['load'] as num?,
    reps: json['reps'] as int?,
    meters: json['meters'] as num?,
    count: json['count'] as int?,
    value: json['value'] as num?,
    rest: json['rest'] as int?,
  );

  final num? load;
  final int? reps;
  final num? meters;
  final int? count;
  final num? value;

  /// The rest after it, in seconds.
  final int? rest;

  /// Its weight or reps were changed.
  bool get hasFigures =>
      load != null ||
      reps != null ||
      meters != null ||
      count != null ||
      value != null;

  Map<String, Object?> toJson() => {
    'load': ?load,
    'reps': ?reps,
    'meters': ?meters,
    'count': ?count,
    'value': ?value,
    'rest': ?rest,
  };
}

/// The sets still to do that were changed by hand, by exercise entry and set
/// number (FR-TRN-08). They stay as you move between sets and exercises, and
/// the server's view of the session is shown through them.
///
/// A change carries forward: a set left alone takes each figure from the
/// nearest set before it that was changed, until a set already done, whose
/// own figures the suggestions follow from then on. Only sets still to do
/// are planned; a done set shows what was logged.
class SetPlans {
  const SetPlans([this._byEntry = const {}]);

  factory SetPlans.fromJson(Map<String, Object?> json) => SetPlans({
    for (final MapEntry(:key, :value) in json.entries)
      key: {
        for (final MapEntry(key: setNo, value: plan)
            in (value! as Map).cast<String, Object?>().entries)
          int.parse(setNo): PlannedSet.fromJson(
            (plan! as Map).cast<String, Object?>(),
          ),
      },
  });

  final Map<String, Map<int, PlannedSet>> _byEntry;

  bool get isEmpty => _byEntry.isEmpty;

  /// Set [setNo] of entry [entryId] as changed by hand, if it was.
  PlannedSet? own(String entryId, int setNo) => _byEntry[entryId]?[setNo];

  /// With set [setNo] of entry [entryId] changed: each figure given replaces
  /// its own, the rest are kept.
  SetPlans change(
    String entryId,
    int setNo, {
    num? load,
    int? reps,
    num? meters,
    int? count,
    num? value,
    int? rest,
  }) {
    final was = own(entryId, setNo);
    final plan = PlannedSet(
      load: load ?? was?.load,
      reps: reps ?? was?.reps,
      meters: meters ?? was?.meters,
      count: count ?? was?.count,
      value: value ?? was?.value,
      rest: rest ?? was?.rest,
    );
    return SetPlans({
      ..._byEntry,
      entryId: {...?_byEntry[entryId], setNo: plan},
    });
  }

  /// Without set [setNo] of entry [entryId]: it was done.
  SetPlans without(String entryId, int setNo) {
    final sets = _byEntry[entryId];
    if (sets == null || !sets.containsKey(setNo)) return this;
    final rest = {...sets}..remove(setNo);
    return SetPlans({
      for (final MapEntry(:key, :value) in _byEntry.entries)
        if (key != entryId) key: value,
      if (rest.isNotEmpty) entryId: rest,
    });
  }

  /// What set [setNo] is planned at, own or carried forward: null when
  /// nothing before it was changed, or it's done.
  PlannedSet? effective(Map<String, Object?> exercise, int setNo) {
    final entryId = exercise['id'] as String?;
    final sets = entryId == null ? null : _byEntry[entryId];
    if (sets == null) return null;
    final done = <int>{
      for (final s
          in (exercise['sets'] as List? ?? const [])
              .cast<Map<String, Object?>>())
        if (s['done'] == true) s['setNo'] as int,
    };
    if (done.contains(setNo)) return null;
    num? load;
    int? reps;
    num? meters;
    int? count;
    num? value;
    int? rest;
    for (var n = setNo; n >= 1 && (n == setNo || !done.contains(n)); n--) {
      final p = sets[n];
      if (p == null) continue;
      load ??= p.load;
      reps ??= p.reps;
      meters ??= p.meters;
      count ??= p.count;
      value ??= p.value;
      rest ??= p.rest;
    }
    final found = PlannedSet(
      load: load,
      reps: reps,
      meters: meters,
      count: count,
      value: value,
      rest: rest,
    );
    return found.hasFigures || rest != null ? found : null;
  }

  /// [view], the API's `WorkoutView` JSON, with each set still to do showing
  /// its plan: as its target's weight and reps, and its rest.
  Map<String, Object?> apply(Map<String, Object?> view) {
    if (isEmpty) return view;
    final exercises = view['exercises'] as List?;
    if (exercises == null) return view;
    return {
      ...view,
      'exercises': [
        for (final e in exercises.cast<Map<String, Object?>>())
          _applyTo(e.cast<String, Object?>()),
      ],
    };
  }

  Map<String, Object?> _applyTo(Map<String, Object?> exercise) {
    if (!_byEntry.containsKey(exercise['id'])) return exercise;
    final sets = (exercise['sets'] as List? ?? const [])
        .cast<Map<String, Object?>>();
    return {
      ...exercise,
      'sets': [
        for (final raw in sets)
          switch (effective(exercise, raw['setNo'] as int)) {
            null => raw,
            final plan => {
              ...raw.cast<String, Object?>(),
              if (plan.load != null || plan.reps != null)
                'suggestion': {
                  ...?(raw['suggestion'] as Map?)?.cast<String, Object?>(),
                  'load': ?plan.load,
                  'reps': ?plan.reps,
                  'basis': planned,
                },
              'restSeconds': ?plan.rest,
            },
          },
      ],
    };
  }

  /// The target's basis on a set changed by hand.
  static const planned = 'PLANNED';

  Map<String, Object?> toJson() => {
    for (final MapEntry(:key, :value) in _byEntry.entries)
      key: {
        for (final MapEntry(key: setNo, value: plan) in value.entries)
          '$setNo': plan.toJson(),
      },
  };
}
