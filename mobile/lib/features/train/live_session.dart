import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../log/day_data.dart';
import 'overview_math.dart';
import 'session_burns.dart';
import 'set_flow.dart';
import 'set_plans.dart';
import 'session_prompts.dart';
import 'set_quantities.dart';
import 'training_ids.dart';
import 'training_op.dart';
import 'training_providers.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

/// The session under way, as the live screen shows it.
class LiveSessionState {
  const LiveSessionState({
    this.view,
    this.pending = 0,
    this.offline = false,
    this.error,
    this.exerciseIndex = 0,
    this.currentSets = const {},
    this.draftLoad,
    this.draftReps,
    this.draftSeconds,
    this.draftMeters,
    this.draftCount,
    this.draftValue,
    this.draftRest,
    this.draftRestOff = false,
    this.restTouched = false,
    this.touched = false,
    this.draftKind = 'WORKING',
    this.draftRpe,
    this.busy = false,
    this.syncing = false,
    this.upNext,
    this.plans = const SetPlans(),
  });

  /// The overview, as the API's `WorkoutView` JSON with any local changes.
  final Map<String, Object?>? view;

  /// Changes waiting to be sent.
  final int pending;

  /// The last attempt to send them found no connection.
  final bool offline;

  /// What went wrong last, ready to show.
  final ApiProblem? error;

  /// The exercise card on screen.
  final int exerciseIndex;

  /// The expanded set of each exercise entry, by entry id.
  final Map<String, int> currentSets;

  /// The current set's weight and reps: the suggestion until touched.
  final num? draftLoad;
  final int? draftReps;

  /// The current set's other quantities (FR-TRN-40), where its exercise
  /// records them: a time, a distance, a count or a number.
  final int? draftSeconds;
  final num? draftMeters;
  final int? draftCount;
  final num? draftValue;

  /// The rest after the current set, in seconds (FR-TRN-27): what was used
  /// after that set last time until changed.
  final int? draftRest;

  /// The open set's Rest tick is off: no timer after it, and no rest
  /// recorded (FR-TRN-10). From its row until changed.
  final bool draftRestOff;

  /// The rest was changed by hand, so a refresh from the server keeps it.
  final bool restTouched;
  final bool touched;
  final String draftKind;

  /// How hard the open set was, as RPE (FR-TRN-12); null when not given.
  final num? draftRpe;
  final bool busy;

  /// Changes are on their way to the server now.
  final bool syncing;

  /// The last set still to do that was open: where to go back to after
  /// correcting a set already logged.
  final SetPlace? upNext;

  /// Sets still to do whose figures were changed by hand (FR-TRN-08): kept
  /// as you move between sets and exercises.
  final SetPlans plans;

  /// The session as shown: the server's, with the sets still to do as
  /// planned.
  WorkoutView? get workout =>
      view == null ? null : WorkoutView.fromJson(plans.apply(view!));

  ExerciseView? get exercise {
    final exercises = workout?.exercises ?? const [];
    if (exercises.isEmpty) return null;
    return exercises[exerciseIndex.clamp(0, exercises.length - 1)];
  }

  /// The expanded set's number in the exercise on screen.
  int? get currentSetNo {
    final e = exercise;
    if (e == null) return null;
    return currentSets[e.id] ?? firstPending(e);
  }

  static int? firstPending(ExerciseView e) => SetFlow.firstPending(e);

  /// The open set's row, if one is open.
  SetView? get currentSet {
    final setNo = currentSetNo;
    return exercise?.sets?.where((s) => s.setNo == setNo).firstOrNull;
  }

  /// The open set is one already logged, being corrected.
  bool get editingDone => currentSet?.done == true;

  LiveSessionState copyWith({
    Map<String, Object?>? view,
    int? pending,
    bool? offline,
    ApiProblem? error,
    bool clearError = false,
    int? exerciseIndex,
    Map<String, int>? currentSets,
    num? draftLoad,
    int? draftReps,
    int? draftSeconds,
    num? draftMeters,
    int? draftCount,
    num? draftValue,
    int? draftRest,
    bool? draftRestOff,
    bool? restTouched,
    bool? touched,
    String? draftKind,
    num? draftRpe,

    /// Takes the open set's effort off.
    bool clearRpe = false,
    bool? busy,
    bool? syncing,
    SetPlace? upNext,
    SetPlans? plans,
    bool clearDraft = false,

    /// The quantities given replace the draft's, and the others are cleared,
    /// so one set's time or distance doesn't carry into another's.
    bool newQuantities = false,
  }) => LiveSessionState(
    view: view ?? this.view,
    pending: pending ?? this.pending,
    offline: offline ?? this.offline,
    error: clearError ? null : error ?? this.error,
    exerciseIndex: exerciseIndex ?? this.exerciseIndex,
    currentSets: currentSets ?? this.currentSets,
    draftLoad: clearDraft ? null : draftLoad ?? this.draftLoad,
    draftReps: clearDraft ? null : draftReps ?? this.draftReps,
    draftSeconds: clearDraft
        ? null
        : draftSeconds ?? (newQuantities ? null : this.draftSeconds),
    draftMeters: clearDraft
        ? null
        : draftMeters ?? (newQuantities ? null : this.draftMeters),
    draftCount: clearDraft
        ? null
        : draftCount ?? (newQuantities ? null : this.draftCount),
    draftValue: clearDraft
        ? null
        : draftValue ?? (newQuantities ? null : this.draftValue),
    draftRest: clearDraft ? null : draftRest ?? this.draftRest,
    draftRestOff: draftRestOff ?? this.draftRestOff,
    restTouched: restTouched ?? this.restTouched,
    touched: touched ?? this.touched,
    draftKind: draftKind ?? this.draftKind,
    draftRpe: clearRpe || clearDraft ? null : draftRpe ?? this.draftRpe,
    busy: busy ?? this.busy,
    syncing: syncing ?? this.syncing,
    upNext: upNext ?? this.upNext,
    plans: plans ?? this.plans,
  );
}

/// What to rest for after a set, and what comes next.
class RestCue {
  const RestCue({
    required this.seconds,
    required this.nextLabel,
    required this.exerciseName,
    this.setId,
    this.nextSetNo,
    this.nextFigures,
  });

  final int seconds;

  /// The number of the set now open, and its target as "78.2 × 6" for a
  /// set of weight and reps, for "Rest over" (FR-TRN-10).
  final int? nextSetNo;
  final String? nextFigures;

  /// The set just done, whose rest this is: changing the timer changes it.
  final String? setId;

  /// "Set 3 · 78.2 kg × 6", or null when the session is done.
  final String? nextLabel;
  final String exerciseName;
}

final liveSessionProvider =
    NotifierProvider<LiveSessionController, LiveSessionState>(
      LiveSessionController.new,
    );

/// Runs the session under way (FR-TRN-08 to FR-TRN-12, FR-TRN-15): changes
/// show at once, are kept on the phone, and reach the server in order when it
/// can be reached.
class LiveSessionController extends Notifier<LiveSessionState> {
  Future<void>? _flushing;

  @override
  LiveSessionState build() {
    final store = ref.read(deviceStoreProvider);
    final cached = store.getString(DeviceKeys.trainingSession);
    final outbox = _outbox();
    final view = cached == null
        ? null
        : (jsonDecode(cached) as Map).cast<String, Object?>();
    final initial = LiveSessionState(
      view: view,
      pending: outbox.length,
      plans: _storedPlans(view?['id'] as String?),
    );
    return _withDraft(initial);
  }

  /// Opens a session: the copy on the phone straight away, then the server's.
  Future<void> open(String workoutId) async {
    if (state.view?['id'] != workoutId) {
      state = _withDraft(
        LiveSessionState(view: null, pending: _outbox().length),
      );
    }
    if (_outbox().isNotEmpty) {
      await sync();
      return;
    }
    try {
      final fresh = await ref
          .read(apiProvider)
          .training
          .getWorkoutsById(id: workoutId);
      _show(fresh.toJson(), keepPlace: state.view?['id'] == workoutId);
    } on Object catch (error) {
      final problem = ApiProblem.from(error);
      state = state.copyWith(
        error: problem,
        offline: problem.kind == ApiProblemKind.offline,
      );
    }
  }

  /// Starts a session from a template (FR-TRN-07). With no connection it
  /// starts from the preview kept on the phone, and the start reaches the
  /// server with everything after it (FR-TRN-15). A session started on the
  /// watch brings its own id, [withId], so asking twice starts it once
  /// (SPEC §8.9).
  Future<String> start(
    String sessionTemplateId, {
    int? weekNo,
    String? withId,
  }) async {
    final store = ref.read(deviceStoreProvider);
    final preview = TrainingCache.preview(store, sessionTemplateId, weekNo);
    final id = withId ?? TrainingIds.next();
    final exerciseIds = preview == null
        ? null
        : [for (final _ in preview['exercises']! as List) TrainingIds.next()];
    final request = StartWorkoutRequest(
      id: id,
      sessionTemplateId: sessionTemplateId,
      weekNo: weekNo,
      exerciseIds: exerciseIds,
    );
    try {
      final view = await ref
          .read(apiProvider)
          .training
          .postWorkouts(body: request);
      _show(view.toJson(), keepPlace: false);
      return view.id!;
    } on Object catch (error) {
      if (preview == null ||
          ApiProblem.from(error).kind != ApiProblemKind.offline) {
        rethrow;
      }
    }
    final startedAt = ref.read(clockProvider)().toUtc();
    final view = (jsonDecode(jsonEncode(preview)) as Map)
        .cast<String, Object?>();
    view['id'] = id;
    view['startedAt'] = startedAt.toIso8601String();
    view['status'] = 'ACTIVE';
    final exercises = (view['exercises']! as List).cast<Map<String, Object?>>();
    for (var i = 0; i < exercises.length; i++) {
      exercises[i]['id'] = exerciseIds![i];
    }
    _enqueue(
      TrainingOp.start(
        StartWorkoutRequest(
          id: request.id,
          sessionTemplateId: request.sessionTemplateId,
          weekNo: request.weekNo,
          exerciseIds: request.exerciseIds,
          startedAt: startedAt,
        ),
      ),
    );
    _show(view, keepPlace: false);
    await TrainingCache.started(store, id);
    return id;
  }

  /// Starts a session with no plan (FR-TRN-28): named [name], with no
  /// exercises until some are added. It needs a connection, since there's
  /// no preview on the phone to start from. [withId] is the watch's id for
  /// it, when started there.
  Future<String> startFree(
    String name, {
    String? sessionTypeId,
    String? withId,
  }) async {
    final id = withId ?? TrainingIds.next();
    final view = await ref
        .read(apiProvider)
        .training
        .postWorkouts(
          body: StartWorkoutRequest(
            id: id,
            name: name,
            sessionTypeId: sessionTypeId,
          ),
        );
    _show(view.toJson(), keepPlace: false);
    return view.id!;
  }

  /// Adds [item] to this session only, at the end, and shows it
  /// (FR-TRN-28). It shows at once; the server's view, with suggestions and
  /// the sets it has learned for the exercise, replaces it once it's there.
  void addExercise(ExerciseItem item) {
    final view = state.view;
    final exerciseId = item.id;
    if (view == null || exerciseId == null) return;
    final copy = jsonDecode(jsonEncode(view)) as Map<String, Object?>;
    final exercises = (copy['exercises'] as List?) ?? <Object?>[];
    if (exercises.length >= 50) return;
    final entryId = TrainingIds.next();
    const sets = 3;
    exercises.add({
      'id': entryId,
      'exerciseId': exerciseId,
      'name': item.name ?? '',
      'ord': exercises.length,
      'plannedSets': sets,
      'setsDone': 0,
      'repMin': 8,
      'repMax': 12,
      'restSeconds': item.defaultRestSeconds ?? 90,
      'unplanned': true,
      // What its sets record, so it shows the right controls at once.
      if (item.records case final records? when records.isNotEmpty)
        'records': [for (final r in records) r.value],
      'unit': ?item.unit,
      'sets': [
        for (var n = 1; n <= sets; n++)
          {'setNo': n, 'done': false, 'notes': ''},
      ],
    });
    copy['exercises'] = exercises;
    copy['setsPlanned'] = (copy['setsPlanned'] as int? ?? 0) + sets;
    _enqueue(
      TrainingOp.addExercise(
        view['id']! as String,
        AddWorkoutExerciseRequest(id: entryId, exerciseId: exerciseId),
      ),
    );
    state = _withDraft(
      state.copyWith(view: copy, exerciseIndex: exercises.length - 1),
    );
    _cache();
    unawaited(sync());
  }

  void selectExercise(int index) {
    state = _withDraft(state.copyWith(exerciseIndex: index));
  }

  void selectSet(int setNo) {
    final e = state.exercise;
    if (e == null) return;
    state = _withDraft(
      state.copyWith(currentSets: {...state.currentSets, e.id!: setNo}),
    );
  }

  /// Opens set [place] (FR-TRN-08).
  void goTo(SetPlace place) {
    final exercises = state.workout?.exercises ?? const <ExerciseView>[];
    if (place.exercise < 0 || place.exercise >= exercises.length) return;
    state = _withDraft(
      state.copyWith(
        exerciseIndex: place.exercise,
        currentSets: {
          ...state.currentSets,
          exercises[place.exercise].id!: place.setNo,
        },
      ),
    );
  }

  /// Where Previous ([by] −1) or Next ([by] 1) goes: every set in turn,
  /// crossing into the exercise before or after. Null at either end.
  SetPlace? stepTarget(int by) {
    final exercises = state.workout?.exercises ?? const <ExerciseView>[];
    if (exercises.isEmpty) return null;
    final index = state.exerciseIndex.clamp(0, exercises.length - 1);
    return SetFlow.step(exercises, index, state.currentSetNo, by);
  }

  /// The previous or next set, crossing into the neighbouring exercise.
  void moveSet(int by) {
    if (stepTarget(by) case final place?) goTo(place);
  }

  /// With this exercise done, the next set left in the session, if any.
  SetPlace? get nextLeft {
    final exercises = state.workout?.exercises ?? const <ExerciseView>[];
    if (exercises.isEmpty) return null;
    return SetFlow.pendingFrom(
      exercises,
      state.exerciseIndex.clamp(0, exercises.length - 1),
    );
  }

  void setLoad(num load) {
    final next = load < 0 ? 0 : load;
    state = state.copyWith(
      draftLoad: next,
      touched: true,
      plans: _planned(load: next),
    );
  }

  void setReps(int reps) {
    final next = reps < 0 ? 0 : reps;
    state = state.copyWith(
      draftReps: next,
      touched: true,
      plans: _planned(reps: next),
    );
  }

  void setSeconds(int seconds) => state = state.copyWith(
    draftSeconds: seconds.clamp(0, 86400),
    touched: true,
  );

  void setMeters(num meters) {
    final next = meters.clamp(0, 1000000);
    state = state.copyWith(
      draftMeters: next,
      touched: true,
      plans: _planned(meters: next),
    );
  }

  void setCount(int count) {
    final next = count.clamp(0, 100000);
    state = state.copyWith(
      draftCount: next,
      touched: true,
      plans: _planned(count: next),
    );
  }

  void setValue(num value) => state = state.copyWith(
    draftValue: value,
    touched: true,
    plans: _planned(value: value),
  );

  /// With the open set, while it's still to do, planned at the figure given
  /// (FR-TRN-08): it keeps it as you move about the session, and the sets
  /// after it follow. Null, changing nothing, on a set already done.
  SetPlans? _planned({
    num? load,
    int? reps,
    num? meters,
    int? count,
    num? value,
    int? rest,
  }) {
    final e = state.exercise;
    final setNo = state.currentSetNo;
    if (e?.id == null || setNo == null || state.editingDone) return null;
    final plans = state.plans.change(
      e!.id!,
      setNo,
      load: load,
      reps: reps,
      meters: meters,
      count: count,
      value: value,
      rest: rest,
    );
    _savePlans(plans);
    return plans;
  }

  /// The open set's figures, ready to log: null while one its exercise
  /// records is missing (FR-TRN-40). Only what it records is sent.
  Map<String, Object?>? _figures(ExerciseView e) {
    final q = quantitiesOf(e);
    final s = state;
    final missing =
        (q.contains(SetQuantity.weight) && s.draftLoad == null) ||
        (q.contains(SetQuantity.reps) && s.draftReps == null) ||
        (q.contains(SetQuantity.time) && (s.draftSeconds ?? 0) == 0) ||
        (q.contains(SetQuantity.distance) && s.draftMeters == null) ||
        (q.contains(SetQuantity.count) && s.draftCount == null) ||
        (q.contains(SetQuantity.number) && s.draftValue == null);
    if (missing) return null;
    return {
      // The weight in the exercise's unit, kept as typed (FR-TRN-49).
      if (q.contains(SetQuantity.weight)) ...{
        'loadEntered': s.draftLoad,
        'unit': unitOf(e).json,
      },
      if (q.contains(SetQuantity.reps)) 'reps': s.draftReps,
      if (q.contains(SetQuantity.time)) 'durationSeconds': s.draftSeconds,
      if (q.contains(SetQuantity.distance)) 'distanceMeters': s.draftMeters,
      if (q.contains(SetQuantity.count)) 'count': s.draftCount,
      if (q.contains(SetQuantity.number)) 'value': s.draftValue,
    };
  }

  /// Whether the open set has every figure its exercise records.
  bool get ready {
    final e = state.exercise;
    return e != null && _figures(e) != null;
  }

  /// Moves the weight by the exercise's step, or the reps by one (FR-TRN-08).
  void stepLoad(int direction) {
    final step = state.exercise?.weightStep ?? 2.5;
    final next = ((state.draftLoad ?? 0) + direction * step) * 100;
    setLoad(next.round() / 100);
  }

  void stepReps(int direction) => setReps((state.draftReps ?? 0) + direction);

  /// The rest after the current set moves by 15 s (FR-TRN-27).
  void stepRest(int direction) {
    final next = ((state.draftRest ?? 0) + direction * restStep).clamp(
      0,
      maxRest,
    );
    state = state.copyWith(
      draftRest: next,
      restTouched: true,
      plans: _planned(rest: next),
    );
  }

  /// The open set's rest, in seconds, as the watch sets it (FR-WATCH-05).
  void setRest(int seconds) {
    final next = seconds.clamp(0, maxRest);
    state = state.copyWith(
      draftRest: next,
      restTouched: true,
      plans: _planned(rest: next),
    );
  }

  /// The open set's Rest tick (FR-TRN-10): off, the set goes straight on
  /// to the next with no timer. Logging it carries it on to the sets after.
  void setRestOff(bool off) {
    state = state.copyWith(draftRestOff: off, restTouched: true);
  }

  static const restStep = 15;
  static const maxRest = 900;

  /// How hard a logged set was, as RPE (FR-TRN-12), given after it: the
  /// watch asks over the rest that follows it (FR-WATCH-06).
  void recordEffort(String setId, num rpe) {
    final view = state.view;
    if (view == null) return;
    final copy = jsonDecode(jsonEncode(view)) as Map<String, Object?>;
    Map<String, Object?>? row;
    for (final e in (copy['exercises']! as List).cast<Map<String, Object?>>()) {
      for (final s in (e['sets']! as List).cast<Map<String, Object?>>()) {
        if (s['id'] == setId) row = s;
      }
    }
    if (row == null || row['done'] != true) return;
    row['rpe'] = rpe;
    _enqueue(TrainingOp.updateSet(setId, UpdateSetRequest(rpe: rpe)));
    state = state.copyWith(view: copy);
    _cache();
    unawaited(sync());
  }

  /// The rest timer after a set was changed (−15 s, +15 s): that set's rest
  /// becomes the new length, so next time starts from it (FR-TRN-27).
  void recordRest(String setId, int seconds) {
    final view = state.view;
    if (view == null) return;
    final rest = seconds.clamp(0, maxRest);
    final copy = jsonDecode(jsonEncode(view)) as Map<String, Object?>;
    Map<String, Object?>? row;
    Map<String, Object?>? exercise;
    for (final e in (copy['exercises']! as List).cast<Map<String, Object?>>()) {
      for (final s in (e['sets']! as List).cast<Map<String, Object?>>()) {
        if (s['id'] == setId) (row, exercise) = (s, e);
      }
    }
    if (row == null || exercise == null || row['done'] != true) return;
    row['restSeconds'] = rest;
    // The sets after it follow it (FR-TRN-27).
    OverviewMath.cascadeRests(exercise);
    // Taps in a row make one change, not one each.
    _replaceOrEnqueue(
      TrainingOp.updateSet(setId, UpdateSetRequest(restSecondsActual: rest)),
    );
    var next = state.copyWith(view: copy);
    // The open set's rest follows, unless it was changed by hand.
    if (!next.restTouched) {
      if (next.currentSet?.restSeconds case final seconds?) {
        next = next.copyWith(draftRest: seconds);
      }
    }
    state = next;
    _cache();
    unawaited(sync());
  }

  void setKind(String kind) => state = state.copyWith(draftKind: kind);

  /// The open set's effort, as RPE, or null to take it off (FR-TRN-12).
  void setRpe(num? rpe) =>
      state = state.copyWith(draftRpe: rpe, clearRpe: rpe == null);

  /// The session's notes: what it was spent on, or anything to remember.
  /// Kept at once, and sent with the session's other changes; a change to
  /// them still waiting to go is replaced, not added to.
  void setNotes(String notes) {
    final view = state.view;
    if (view == null || (view['notes'] ?? '') == notes) return;
    _replaceOrEnqueue(
      TrainingOp.updateWorkout(
        view['id']! as String,
        UpdateWorkoutRequest(notes: notes),
      ),
    );
    state = state.copyWith(view: {...view, 'notes': notes});
    _cache();
    unawaited(sync());
  }

  /// Logs the current set and moves to the next. Returns what to rest for.
  /// A set logged on the watch brings its own [setId] and time [at], so
  /// sending it twice logs it once (SPEC §8.9), and the heart rate the watch
  /// measured over it (FR-WATCH-08).
  RestCue? completeSet({
    num? bodyweight,
    String? setId,
    DateTime? at,
    int? heartRateAvg,
    int? heartRateMax,
  }) {
    final view = state.view;
    final e = state.exercise;
    final setNo = state.currentSetNo;
    final rest = state.draftRest ?? e?.restSeconds ?? 90;
    final restOff = state.draftRestOff;
    final figures = e == null ? null : _figures(e);
    if (view == null ||
        e == null ||
        setNo == null ||
        figures == null ||
        state.editingDone) {
      return null;
    }
    final id =
        e.sets?.where((s) => s.setNo == setNo).firstOrNull?.id ??
        setId ??
        TrainingIds.next();
    final known = bodyweight ?? _lastBodyweight();
    final when = at ?? ref.read(clockProvider)();
    final updated = OverviewMath.logSet(
      view,
      entryId: e.id!,
      setNo: setNo,
      setId: id,
      entered: figures['loadEntered'] as num?,
      unit: unitOf(e),
      reps: figures['reps'] as int?,
      seconds: figures['durationSeconds'] as int?,
      meters: figures['distanceMeters'] as num?,
      count: figures['count'] as int?,
      value: figures['value'] as num?,
      kind: state.draftKind,
      rpe: state.draftRpe,
      bodyweight: known,
      // Off keeps the length for when it's back on, and records no rest.
      rest: restOff ? null : rest,
      restOff: restOff,
      at: when,
    );
    _enqueue(
      TrainingOp.logSet(
        view['id']! as String,
        LogSetRequest(
          id: id,
          workoutExerciseId: e.id!,
          setNo: setNo,
          kind: LogSetRequestKind.fromJson(state.draftKind),
          loadEntered: figures['loadEntered'] as num?,
          unit: figures['unit'] == null
              ? null
              : LogSetRequestUnit.fromJson(figures['unit']),
          reps: figures['reps'] as int?,
          durationSeconds: figures['durationSeconds'] as int?,
          distanceMeters: figures['distanceMeters'] as num?,
          count: figures['count'] as int?,
          value: figures['value'] as num?,
          rpe: state.draftRpe,
          completedAt: when.toUtc(),
          restOff: restOff ? true : null,
          restSecondsActual: restOff ? null : rest,
          bodyweightKg:
              known != null &&
                  WeightRule.parse(e.weightRule?.value).needsBodyweight
              ? known
              : null,
          heartRateAvg: heartRateAvg,
          heartRateMax: heartRateMax,
        ),
      ),
    );
    // Move on: the next set left here, the other exercise of a superset in
    // turn, else the next exercise with a set left (FR-TRN-08).
    final plans = state.plans.without(e.id!, setNo);
    _savePlans(plans);
    final next = _moveOn(
      state.copyWith(
        view: updated,
        draftKind: 'WORKING',
        clearRpe: true,
        plans: plans,
      ),
      from: e.id!,
      place: SetFlow.afterLogging(
        WorkoutView.fromJson(updated).exercises ?? const [],
        state.exerciseIndex,
        setNo,
      ),
    );
    state = next;
    _cache();
    unawaited(sync());

    // No rest after the last set of the last exercise, or when nothing's
    // left: the session is done.
    final lastOfSession =
        e.id == state.workout?.exercises?.lastOrNull?.id &&
        setNo >= (e.sets?.length ?? 0);
    return _cue(
      // The Rest tick off: no timer (FR-TRN-10).
      rest: restOff ? 0 : rest,
      setId: id,
      fallbackName: e.name ?? '',
      done: lastOfSession,
    );
  }

  /// What to rest for after set [setId], naming the set now open.
  RestCue _cue({
    required int rest,
    required String setId,
    required String fallbackName,
    required bool done,
  }) {
    final nextExercise = state.exercise;
    final nextSet = state.currentSetNo;
    final nextRow = nextExercise?.sets
        ?.where((s) => s.setNo == nextSet)
        .firstOrNull;
    final open = !done && nextRow != null && nextSet != null;
    final figures = open && isWeightAndReps(quantitiesOf(nextExercise))
        ? '${_label(_suggested(nextRow, unitOf(nextExercise)))} × '
              '${nextRow.suggestion?.reps ?? '–'}'
        : null;
    return RestCue(
      seconds: rest,
      setId: setId,
      exerciseName: nextExercise?.name ?? fallbackName,
      nextSetNo: open ? nextSet : null,
      nextFigures: figures,
      nextLabel: !open
          ? null
          : figures != null
          ? '$nextSet · ${_label(_suggested(nextRow, unitOf(nextExercise)))} '
                '${unitOf(nextExercise).json.toLowerCase()} × '
                '${nextRow.suggestion?.reps ?? '–'}'
          : '$nextSet',
    );
  }

  /// Whether set [setNo] of the exercise on screen can be logged from its
  /// row's tick (FR-TRN-08): a set still to do, of an exercise measured in
  /// weight and reps, with a target to log.
  bool canTick(ExerciseView exercise, SetView row) =>
      row.done != true &&
      isWeightAndReps(quantitiesOf(exercise)) &&
      row.suggestion?.load != null &&
      row.suggestion?.reps != null;

  /// Logs set [setNo] of the exercise on screen as its row shows it, from
  /// its tick (FR-TRN-08), as Complete set would. When it wasn't the set
  /// open, the screen goes back to the set you were up to while that's
  /// still to do, and the rest names it.
  RestCue? tickSet(int setNo, {num? bodyweight}) {
    final e = state.exercise;
    final row = e?.sets?.where((s) => s.setNo == setNo).firstOrNull;
    if (e == null || row == null || !canTick(e, row)) return null;
    final open = state.currentSetNo;
    if (open == setNo) return completeSet(bodyweight: bodyweight);
    final back = open == null
        ? null
        : (exercise: state.exerciseIndex, setNo: open);
    final before = state;
    selectSet(setNo);
    if (!ready || state.editingDone) {
      state = before;
      return null;
    }
    final cue = completeSet(bodyweight: bodyweight);
    if (cue == null) {
      state = before;
      return null;
    }
    final exercises = state.workout?.exercises ?? const <ExerciseView>[];
    final stillToDo =
        back != null &&
        back.exercise < exercises.length &&
        exercises[back.exercise].sets?.any(
              (s) => s.setNo == back.setNo && s.done != true,
            ) ==
            true;
    if (!stillToDo) return cue;
    goTo(back);
    return _cue(
      rest: cue.seconds,
      setId: cue.setId!,
      fallbackName: e.name ?? '',
      done: cue.nextLabel == null,
    );
  }

  /// Changes an exercise's own note (FR-TRN-08): the library's, so it
  /// carries to every session and the exercise's page. Queued like a set,
  /// so it works offline.
  void setExerciseNote(String exerciseId, String note) {
    final view = state.view;
    if (view == null) return;
    final text = note.trim();
    final copy = Map<String, Object?>.from(view);
    copy['exercises'] = [
      for (final x
          in (view['exercises'] as List? ?? const [])
              .cast<Map<String, Object?>>())
        x['exerciseId'] == exerciseId ? {...x, 'notes': text} : x,
    ];
    _enqueue(
      TrainingOp.updateLibraryExercise(
        exerciseId,
        UpdateExerciseRequest(notes: text),
      ),
    );
    state = state.copyWith(view: copy);
    _cache();
    unawaited(sync());
  }

  /// Sets the bar exercise [exerciseId] is loaded on, for the plate
  /// calculator (FR-TRN-20), in the exercise's unit. Queued like a set.
  void setBarLoad(String exerciseId, num bar) {
    final view = state.view;
    if (view == null) return;
    final copy = Map<String, Object?>.from(view);
    copy['exercises'] = [
      for (final x
          in (view['exercises'] as List? ?? const [])
              .cast<Map<String, Object?>>())
        x['exerciseId'] == exerciseId ? {...x, 'barLoad': bar} : x,
    ];
    _enqueue(
      TrainingOp.updateLibraryExercise(
        exerciseId,
        UpdateExerciseRequest(barLoad: bar),
      ),
    );
    state = state.copyWith(view: copy);
    _cache();
    unawaited(sync());
  }

  /// Whether warm-ups can be added before the working sets of [exercise]
  /// (FR-TRN-20): none of its sets is done yet, it has none planned, and
  /// there's room for [count] more sets.
  bool canAddWarmups(ExerciseView exercise, int count) =>
      count > 0 &&
      isWeightAndReps(quantitiesOf(exercise)) &&
      (exercise.warmupSets ?? 0) == 0 &&
      !(exercise.sets ?? const <SetView>[]).any((s) => s.done == true) &&
      (exercise.sets?.length ?? 0) + count <= 12;

  /// Adds [sets] as warm-ups before the working sets of the exercise on
  /// screen (FR-TRN-20), each planned at its weight and reps, and opens the
  /// first. The working sets keep their plans and stay lined up with last
  /// time's.
  bool addWarmups(List<({num load, int reps})> sets) {
    final view = state.view;
    final e = state.exercise;
    final entryId = e?.id;
    if (view == null || e == null || entryId == null) return false;
    if (!canAddWarmups(e, sets.length)) return false;
    final n = sets.length;
    final copy = jsonDecode(jsonEncode(view)) as Map<String, Object?>;
    final exercise = (copy['exercises']! as List)
        .cast<Map<String, Object?>>()
        .firstWhere((x) => x['id'] == entryId);
    final planned = (exercise['plannedSets'] as int? ?? 0) + n;
    final working = (exercise['sets']! as List).cast<Map<String, Object?>>();
    exercise['sets'] = [
      for (var i = 1; i <= n; i++)
        {'setNo': i, 'done': false, 'kind': 'WARMUP', 'notes': ''},
      for (final row in working) {...row, 'setNo': (row['setNo'] as int) + n},
    ];
    exercise['plannedSets'] = planned;
    exercise['warmupSets'] = n;
    OverviewMath.cascadeRests(exercise);
    _enqueue(
      TrainingOp.updateExercise(
        view['id']! as String,
        entryId,
        UpdateWorkoutExerciseRequest(plannedSets: planned, warmupSets: n),
      ),
    );
    var plans = state.plans.shifted(entryId, n);
    for (var i = 0; i < n; i++) {
      plans = plans.change(
        entryId,
        i + 1,
        load: sets[i].load,
        reps: sets[i].reps,
      );
    }
    _savePlans(plans);
    state = _withDraft(
      state.copyWith(
        view: copy,
        plans: plans,
        currentSets: {...state.currentSets, entryId: 1},
      ),
    );
    _cache();
    unawaited(sync());
    return true;
  }

  /// Saves changes to the open set when it was already logged (FR-TRN-08):
  /// its weight, reps, kind and rest. Its time stays, no rest timer starts,
  /// and the screen goes back to the set you were up to.
  bool saveSet({num? bodyweight}) {
    final view = state.view;
    final e = state.exercise;
    final row = state.currentSet;
    final setNo = state.currentSetNo;
    final setId = row?.id;
    final figures = e == null ? null : _figures(e);
    if (view == null ||
        e == null ||
        row == null ||
        setNo == null ||
        setId == null ||
        row.done != true ||
        figures == null) {
      return false;
    }
    final known = row.bodyweightUsed ?? bodyweight ?? _lastBodyweight();
    final rest = state.restTouched ? state.draftRest : null;
    final updated = OverviewMath.logSet(
      view,
      entryId: e.id!,
      setNo: setNo,
      setId: setId,
      entered: figures['loadEntered'] as num?,
      unit: unitOf(e),
      reps: figures['reps'] as int?,
      seconds: figures['durationSeconds'] as int?,
      meters: figures['distanceMeters'] as num?,
      count: figures['count'] as int?,
      value: figures['value'] as num?,
      kind: state.draftKind,
      rpe: state.draftRpe,
      bodyweight: known,
      rest: rest ?? row.restSeconds,
      at: row.completedAt ?? ref.read(clockProvider)(),
    );
    _enqueue(
      TrainingOp.updateSet(
        setId,
        UpdateSetRequest(
          kind: UpdateSetRequestKind.fromJson(state.draftKind),
          loadEntered: figures['loadEntered'] as num?,
          unit: figures['unit'] == null
              ? null
              : UpdateSetRequestUnit.fromJson(figures['unit']),
          reps: figures['reps'] as int?,
          durationSeconds: figures['durationSeconds'] as int?,
          distanceMeters: figures['distanceMeters'] as num?,
          count: figures['count'] as int?,
          value: figures['value'] as num?,
          rpe: state.draftRpe,
          clearRpe: state.draftRpe == null ? true : null,
          restSecondsActual: rest,
        ),
      ),
    );
    final exercises = WorkoutView.fromJson(updated).exercises ?? const [];
    final index = state.exerciseIndex.clamp(0, exercises.length - 1);
    final up = state.upNext;
    final back =
        up != null &&
            up.exercise < exercises.length &&
            exercises[up.exercise].sets?.any(
                  (s) => s.setNo == up.setNo && s.done != true,
                ) ==
                true
        ? up
        : SetFlow.pendingFrom(exercises, index);
    state = _moveOn(
      state.copyWith(view: updated, draftKind: 'WORKING', clearRpe: true),
      from: e.id!,
      place: back,
    );
    _cache();
    unawaited(sync());
    return true;
  }

  /// "Do again" (FR-TRN-12): a new set at the end of the exercise with the
  /// open set's weight, reps and kind, opened ready to log.
  void repeatSet() {
    final row = state.currentSet;
    final before = state;
    final e = state.exercise;
    if (row == null || e == null || _figures(e) == null) return;
    if (!addSet()) return;
    state = state.copyWith(
      draftLoad: before.draftLoad,
      draftReps: before.draftReps,
      draftSeconds: before.draftSeconds,
      draftMeters: before.draftMeters,
      draftCount: before.draftCount,
      draftValue: before.draftValue,
      draftKind: before.draftKind,
      touched: true,
    );
    // The new set keeps those figures as you move about (FR-TRN-08).
    state = state.copyWith(
      plans: _planned(
        load: before.draftLoad,
        reps: before.draftReps,
        meters: before.draftMeters,
        count: before.draftCount,
        value: before.draftValue,
      ),
    );
  }

  /// Leaves exercise [from] and opens [place], or no set when it's null.
  LiveSessionState _moveOn(
    LiveSessionState s, {
    required String from,
    required SetPlace? place,
  }) {
    final exercises = s.workout?.exercises ?? const <ExerciseView>[];
    final currentSets = Map<String, int>.from(s.currentSets)..remove(from);
    if (place == null || place.exercise >= exercises.length) {
      return _withDraft(s.copyWith(currentSets: currentSets));
    }
    currentSets[exercises[place.exercise].id!] = place.setNo;
    return _withDraft(
      s.copyWith(exerciseIndex: place.exercise, currentSets: currentSets),
    );
  }

  /// Adds a set to the exercise on screen and opens it (FR-TRN-12). False
  /// when it has the most sets already.
  bool addSet() {
    final view = state.view;
    final e = state.exercise;
    if (view == null || e == null) return false;
    final planned = (e.sets?.length ?? 0) + 1;
    if (planned > 12) return false;
    final copy = jsonDecode(jsonEncode(view)) as Map<String, Object?>;
    final exercise = (copy['exercises']! as List)
        .cast<Map<String, Object?>>()
        .firstWhere((x) => x['id'] == e.id);
    exercise['plannedSets'] = planned;
    (exercise['sets']! as List).add({
      'setNo': planned,
      'done': false,
      'notes': '',
    });
    OverviewMath.cascadeRests(exercise);
    copy['setsPlanned'] = (copy['setsPlanned'] as int? ?? 0) + 1;
    _enqueue(
      TrainingOp.updateExercise(
        view['id']! as String,
        e.id!,
        UpdateWorkoutExerciseRequest(plannedSets: planned),
      ),
    );
    state = _withDraft(
      state.copyWith(
        view: copy,
        currentSets: {...state.currentSets, e.id!: planned},
      ),
    );
    _cache();
    unawaited(sync());
    return true;
  }

  /// Sends what's waiting, in order. Safe to call any time.
  Future<void> sync() =>
      // A microtask on, so it can be called while a screen builds.
      _flushing ??= Future.microtask(_flush)
          .whenComplete(() => _flushing = null);

  Future<void> _flush() async {
    final dio = ref.read(dioProvider);
    var outbox = _outbox();
    if (outbox.isEmpty) return;
    Map<String, Object?>? latest;
    final finished = <String>[];
    state = state.copyWith(syncing: true);
    try {
      await _send(dio, outbox, (view) => latest = view, finished);
    } finally {
      if (ref.mounted) state = state.copyWith(syncing: false);
    }
    if (!ref.mounted) return;
    outbox = _outbox();
    if (outbox.isEmpty) state = state.copyWith(offline: false, pending: 0);
    // Only the session on screen takes the server's view; one finished
    // offline has gone from here already.
    if (latest case final view? when view['id'] == state.view?['id']) {
      _show(view, keepPlace: true);
    }
    if (finished.isNotEmpty) await _finishedOnServer(finished);
  }

  Future<void> _send(
    Dio dio,
    List<TrainingOp> outbox,
    void Function(Map<String, Object?>) latest,
    List<String> finished,
  ) async {
    while (outbox.isNotEmpty) {
      final op = outbox.first;
      try {
        final response = await dio.request<Object?>(
          op.path,
          data: op.body,
          options: securedOptions.copyWith(method: op.method),
        );
        if (response.data case final Map<dynamic, dynamic> body
            when body.containsKey('exercises')) {
          latest(body.cast<String, Object?>());
        }
        if (_finishedId(op) case final id?) finished.add(id);
      } on DioException catch (error) {
        final problem = ApiProblem.from(error);
        if (problem.kind == ApiProblemKind.offline) {
          state = state.copyWith(offline: true, pending: outbox.length);
          return;
        }
        // The server refused it: drop it, say why, and take the server's view.
        state = state.copyWith(error: problem);
        if (_finishedId(op) case final id?) finished.add(id);
      }
      // Read it again: changes made while this one was on its way were added.
      outbox = _outbox().sublist(1);
      _saveOutbox(outbox);
      state = state.copyWith(pending: outbox.length);
    }
  }

  /// The session a queued finish is for.
  static String? _finishedId(TrainingOp op) => op.finishes;

  /// Sessions finished offline have reached the server: the phone's copies
  /// go, and the coach estimates their burn (FR-TRN-14).
  Future<void> _finishedOnServer(List<String> ids) async {
    await TrainingCache.forgetFinished(ref.read(deviceStoreProvider), ids);
    if (!ref.mounted) return;
    ref.read(entriesChangedProvider.notifier).changed();
    for (final id in ids) {
      ref.invalidate(workoutProvider(id));
    }
    await estimateSessionBurns(ref);
  }

  /// Finishes the session (FR-TRN-13). With no connection it finishes on the
  /// phone: the finish waits with the session's other changes, and the
  /// summary is worked out here until the server has it (FR-TRN-15,
  /// NFR-UX-06). [totals] are figures for the type's recorded totals, by
  /// key, such as what a money check-in reviewed (FR-MON-13). [worn] is what
  /// the watch app measured over the session (FR-WATCH-08): its burn, one
  /// more device's that the server compares with the others, and its heart
  /// rate.
  Future<WorkoutView> finish({
    Map<String, num>? totals,
    WornMeasure? worn,
  }) async {
    unawaited(ref.read(sessionPromptsProvider).cancel());
    final view = state.view!;
    final id = view['id']! as String;
    state = state.copyWith(busy: true, clearError: true);
    try {
      await sync();
      if (_outbox().isEmpty) {
        try {
          final done = await ref
              .read(apiProvider)
              .training
              .postWorkoutsByIdFinish(
                id: id,
                body: FinishWorkoutRequest(
                  totals: totals,
                  wearKcal: worn?.kcal,
                  heartRateAvg: worn?.heartRateAvg,
                  heartRateMax: worn?.heartRateMax,
                ),
              );
          _clear();
          return await _withCoachBurn(id, done);
        } on Object catch (error) {
          if (ApiProblem.from(error).kind != ApiProblemKind.offline) rethrow;
        }
      }
      final endedAt = ref.read(clockProvider)();
      _enqueue(
        TrainingOp.finish(
          id,
          FinishWorkoutRequest(
            endedAt: endedAt.toUtc(),
            totals: totals,
            wearKcal: worn?.kcal,
            heartRateAvg: worn?.heartRateAvg,
            heartRateMax: worn?.heartRateMax,
          ),
        ),
      );
      final finished = OverviewMath.finish(view, endedAt: endedAt);
      await TrainingCache.keepFinished(ref.read(deviceStoreProvider), finished);
      _clearSession();
      return WorkoutView.fromJson(finished);
    } finally {
      if (ref.mounted) state = state.copyWith(busy: false);
    }
  }

  /// Asks the coach for the finished session's burn from its sets
  /// (FR-TRN-14), and shows the session with it once it's in. If it can't be
  /// had now, the summary shows the stand-in from the session's length, and
  /// the app asks again when it next opens.
  ///
  /// The server logged the session as an activity, so screens that count
  /// entries, such as Trends' gym attendance, reload even when no burn could
  /// be estimated (an estimate reloads them itself).
  Future<WorkoutView> _withCoachBurn(String id, WorkoutView done) async {
    if (await estimateSessionBurns(ref) == 0) {
      if (ref.mounted) ref.read(entriesChangedProvider.notifier).changed();
      return done;
    }
    try {
      return await ref.read(apiProvider).training.getWorkoutsById(id: id);
    } on Exception {
      return done;
    }
  }

  /// Discards the session and everything in it. One that never reached the
  /// server just goes from the phone; with no connection, the delete waits
  /// with the other changes.
  Future<void> discard() async {
    // Its prompts end with it (FR-NOT-05).
    unawaited(ref.read(sessionPromptsProvider).cancel());
    final id = state.view?['id'] as String?;
    if (id == null) return _clear();
    final outbox = _outbox();
    final neverSent = outbox.any((op) => op.starts && op.body?['id'] == id);
    if (neverSent) {
      _saveOutbox([
        for (final op in outbox)
          if (!op.path.contains(id) && op.body?['id'] != id) op,
      ]);
      return _clearSession();
    }
    if (outbox.isEmpty) {
      try {
        await ref.read(apiProvider).training.deleteWorkoutsById(id: id);
        return _clear();
      } on Object catch (error) {
        if (ApiProblem.from(error).kind != ApiProblemKind.offline) rethrow;
      }
    }
    _enqueue(TrainingOp.discard(id));
    _clearSession();
  }

  void dismissError() => state = state.copyWith(clearError: true);

  // --- Inside ---

  void _show(Map<String, Object?> view, {required bool keepPlace}) {
    final next = keepPlace
        ? state.copyWith(view: view, clearError: true)
        : LiveSessionState(
            view: view,
            pending: state.pending,
            plans: _storedPlans(view['id'] as String?),
          );
    state = _withDraft(next, keepTouched: keepPlace);
    _cache();
  }

  /// Fills the current set's weight and reps from its suggestion, or from
  /// what was logged, unless the user has already changed them.
  LiveSessionState _withDraft(LiveSessionState s, {bool keepTouched = false}) {
    if (keepTouched && s.touched) return s;
    final keepRest = keepTouched && s.restTouched;
    final e = s.exercise;
    final setNo = s.currentSetNo;
    final row = e?.sets?.where((x) => x.setNo == setNo).firstOrNull;
    if (row == null) {
      return s.copyWith(clearDraft: true, touched: false, restTouched: false);
    }
    final earlier = e!.sets!
        .where((x) => x.done == true && (x.setNo ?? 0) < setNo!)
        .lastOrNull;
    final count = s.workout?.exercises?.length ?? 1;
    // A set still to do that was planned by hand shows its plan, as yours.
    final raw = (s.view?['exercises'] as List?)
        ?.cast<Map<String, Object?>>()
        .where((x) => x['id'] == e.id)
        .firstOrNull;
    final plan = row.done == true || raw == null
        ? null
        : s.plans.effective(raw, setNo!);
    final own = row.done == true ? null : s.plans.own(e.id!, setNo!);
    return s.copyWith(
      upNext: row.done == true
          ? null
          : (exercise: s.exerciseIndex.clamp(0, count - 1), setNo: setNo!),
      draftRest: keepRest
          ? s.draftRest
          : row.restSeconds ?? e.restSeconds ?? 90,
      draftRestOff: keepRest
          ? s.draftRestOff
          : row.restOff ?? e.restAfter == false,
      restTouched: keepRest,
      // Weights in the exercise's unit (FR-TRN-49): a done set as typed, or
      // converted when it was typed in the other unit.
      draftLoad: row.done == true
          ? amountIn(row.toJson(), unitOf(e))
          : _suggested(row, unitOf(e)) ??
                (earlier == null
                    ? null
                    : amountIn(earlier.toJson(), unitOf(e))),
      draftReps: row.done == true
          ? row.reps
          : row.suggestion?.reps ?? earlier?.reps ?? e.repMin,
      // A time starts at zero for the timer, a distance or count from its
      // target or the set before; a number from the set before.
      newQuantities: true,
      draftSeconds: row.done == true ? row.durationSeconds : null,
      draftMeters: row.done == true
          ? row.distanceMeters
          : plan?.meters ?? earlier?.distanceMeters ?? e.targetMeters,
      draftCount: row.done == true
          ? row.count
          : plan?.count ?? earlier?.count ?? e.targetCount,
      draftValue: row.done == true ? row.value : plan?.value ?? earlier?.value,
      touched: own?.hasFigures ?? false,
      // A set still to do is a working set unless it's a warm-up planned
      // before them (FR-TRN-20).
      draftKind: row.kind?.value ?? 'WORKING',
      draftRpe: row.done == true ? row.rpe : null,
      clearRpe: row.done != true || row.rpe == null,
    );
  }

  /// The suggested weight for [row], in [unit]: the server gives it in the
  /// exercise's unit, else in kg alone.
  static num? _suggested(SetView row, WeightUnit unit) {
    final suggestion = row.suggestion;
    if (suggestion?.amount case final amount?) return amount;
    final kg = suggestion?.load;
    return kg == null ? null : (unit.fromKg(kg) * 100).round() / 100;
  }

  /// After the open exercise's unit changed: the session from the server
  /// again, with the open set's figures in the new unit.
  Future<void> reloadForUnit() async {
    final id = state.view?['id'] as String?;
    if (id == null) return;
    state = state.copyWith(touched: false);
    await open(id);
  }

  num? _lastBodyweight() {
    for (final e in state.workout?.exercises ?? const <ExerciseView>[]) {
      for (final s in e.sets ?? const <SetView>[]) {
        if (s.bodyweightUsed != null) return s.bodyweightUsed;
      }
    }
    return null;
  }

  static String _label(num? load) {
    if (load == null) return '–';
    return load == load.roundToDouble()
        ? load.round().toString()
        : load.toString();
  }

  /// The plans kept on the phone for session [workoutId], if any.
  SetPlans _storedPlans(String? workoutId) {
    final raw = ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.trainingPlans);
    if (raw == null || workoutId == null) return const SetPlans();
    final json = (jsonDecode(raw) as Map).cast<String, Object?>();
    if (json['workout'] != workoutId) return const SetPlans();
    return SetPlans.fromJson((json['plans']! as Map).cast<String, Object?>());
  }

  /// Keeps [plans] on the phone with the session they belong to, so they
  /// last as long as it does.
  void _savePlans(SetPlans plans) {
    final id = state.view?['id'];
    if (id == null) return;
    unawaited(
      ref
          .read(deviceStoreProvider)
          .setString(
            DeviceKeys.trainingPlans,
            jsonEncode({'workout': id, 'plans': plans.toJson()}),
          ),
    );
  }

  List<TrainingOp> _outbox() {
    final raw = ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.trainingOutbox);
    if (raw == null) return [];
    return (jsonDecode(raw) as List)
        .map((e) => TrainingOp.fromJson((e as Map).cast<String, Object?>()))
        .toList();
  }

  /// Queues [op], in place of the last change still waiting if it changes
  /// the same thing the same way, unless that one is already on its way.
  void _replaceOrEnqueue(TrainingOp op) {
    final outbox = _outbox();
    if (outbox.isNotEmpty &&
        (_flushing == null || outbox.length > 1) &&
        outbox.last.sameChangeAs(op)) {
      _saveOutbox(outbox.sublist(0, outbox.length - 1));
    }
    _enqueue(op);
  }

  void _enqueue(TrainingOp op) {
    final outbox = [..._outbox(), op];
    _saveOutbox(outbox);
    state = state.copyWith(pending: outbox.length);
  }

  void _saveOutbox(List<TrainingOp> outbox) {
    unawaited(
      ref
          .read(deviceStoreProvider)
          .setString(
            DeviceKeys.trainingOutbox,
            jsonEncode([for (final op in outbox) op.toJson()]),
          ),
    );
  }

  void _cache() {
    final view = state.view;
    if (view == null) return;
    unawaited(
      ref
          .read(deviceStoreProvider)
          .setString(DeviceKeys.trainingSession, jsonEncode(view)),
    );
  }

  void _clear() {
    final store = ref.read(deviceStoreProvider);
    unawaited(store.remove(DeviceKeys.trainingSession));
    unawaited(store.remove(DeviceKeys.trainingOutbox));
    unawaited(store.remove(DeviceKeys.trainingPlans));
    state = const LiveSessionState();
  }

  /// Ends the session on the phone, keeping its changes still to send.
  void _clearSession() {
    final store = ref.read(deviceStoreProvider);
    unawaited(store.remove(DeviceKeys.trainingSession));
    unawaited(store.remove(DeviceKeys.trainingPlans));
    final pending = _outbox().length;
    state = LiveSessionState(pending: pending, offline: pending > 0);
  }
}

/// What the watch app measured over a session (FR-WATCH-08); each null when
/// it measured none.
typedef WornMeasure = ({int? kcal, int? heartRateAvg, int? heartRateMax});
