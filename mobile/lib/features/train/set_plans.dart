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

  /// Each figure this plan leaves alone taken from [other].
  PlannedSet orElse(PlannedSet other) => PlannedSet(
    load: load ?? other.load,
    reps: reps ?? other.reps,
    meters: meters ?? other.meters,
    count: count ?? other.count,
    value: value ?? other.value,
    rest: rest ?? other.rest,
  );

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

  /// With entry [entryId]'s sets moved [by] places on, as when warm-ups
  /// are added before them (FR-TRN-20).
  SetPlans shifted(String entryId, int by) {
    final sets = _byEntry[entryId];
    if (sets == null) return this;
    return SetPlans({
      ..._byEntry,
      entryId: {
        for (final MapEntry(:key, :value) in sets.entries) key + by: value,
      },
    });
  }

  /// What set [setNo] is planned at, own or carried forward: null when
  /// nothing before it was changed, or it's done. A plan carries forward
  /// only to sets of its kind, so a warm-up's never reaches a working set.
  PlannedSet? effective(Map<String, Object?> exercise, int setNo) {
    final entryId = exercise['id'] as String?;
    final sets = entryId == null ? null : _byEntry[entryId];
    if (sets == null) return null;
    final rows = (exercise['sets'] as List? ?? const [])
        .cast<Map<String, Object?>>();
    final done = _done(rows);
    if (done.contains(setNo)) return null;
    final warmups = _warmups(rows);
    bool warm(int n) => warmups.contains(n);
    var found = const PlannedSet();
    for (
      var n = setNo;
      n >= 1 && (n == setNo || (!done.contains(n) && warm(n) == warm(setNo)));
      n--
    ) {
      if (sets[n] case final p?) found = found.orElse(p);
    }
    return found.hasFigures || found.rest != null ? found : null;
  }

  static Set<int> _done(List<Map<String, Object?>> rows) => {
    for (final s in rows)
      if (s['done'] == true) s['setNo'] as int,
  };

  static Set<int> _warmups(List<Map<String, Object?>> rows) => {
    for (final s in rows)
      if (s['kind'] == 'WARMUP') s['setNo'] as int,
  };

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
                  // As typed, in the exercise's unit (FR-TRN-49).
                  'amount': ?plan.load,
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
