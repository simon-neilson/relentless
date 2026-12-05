import 'local_workout.dart';

import 'dart:convert';

import '../../api/generated/relentless_api.dart';
import 'live_draft.dart';
import 'live_state.dart';
import 'overview_math.dart';
import 'set_figures.dart';
import 'set_flow.dart';
import 'set_plans.dart';
import 'set_quantities.dart';
import 'training_op.dart';
import 'weight_units.dart';

/// A change to the session under way, worked out from its state alone: the
/// state it leaves, and what the server must be told. LiveSessionController
/// carries it out: it queues [ops], keeps [state.plans] when [keepPlans],
/// keeps the session on the phone and sends it.
class LiveChange {
  const LiveChange(
    this.state, {
    this.ops = const [],
    this.replace = false,
    this.keepPlans = false,
  });

  final LiveSessionState state;
  final List<TrainingOp> ops;

  /// The op replaces the last one waiting that changes the same thing the
  /// same way, so taps in a row make one change, not one each.
  final bool replace;

  /// The plans changed, and the phone keeps them with the session.
  final bool keepPlans;
}

/// A set logged: the change, and what to rest for after it.
typedef LoggedSet = ({LiveChange change, RestCue cue});

/// The reducer half of the live session (FR-TRN-08 to FR-TRN-12): each
/// change as a pure function of the state, with no phone, clock or server.
/// LiveSessionController is the effects half, as the watch's SessionEngine
/// is to its link.
abstract final class LiveChanges {
  static const restStep = 15;
  static const maxRest = 900;

  /// [s] with the exercise at [index] on screen.
  static LiveSessionState selectExercise(LiveSessionState s, int index) =>
      withDraft(s.copyWith(exerciseIndex: index));

  /// [s] with set [setNo] of the exercise on screen open.
  static LiveSessionState selectSet(LiveSessionState s, int setNo) {
    final e = s.exercise;
    if (e == null) return s;
    return withDraft(s.copyWith(currentSets: {...s.currentSets, e.id: setNo}));
  }

  /// [s] with set [place] open (FR-TRN-08), or [s] when there's no such
  /// exercise.
  static LiveSessionState goTo(LiveSessionState s, SetPlace place) {
    final exercises = s.exercises;
    if (place.exercise < 0 || place.exercise >= exercises.length) return s;
    return withDraft(
      s.copyWith(
        exerciseIndex: place.exercise,
        currentSets: {
          ...s.currentSets,
          exercises[place.exercise].id: place.setNo,
        },
      ),
    );
  }

  /// Where Previous ([by] −1) or Next ([by] 1) goes: every set in turn,
  /// crossing into the exercise before or after. Null at either end.
  static SetPlace? stepTarget(LiveSessionState s, int by) {
    final exercises = s.exercises;
    if (exercises.isEmpty) return null;
    final index = s.exerciseIndex.clamp(0, exercises.length - 1);
    return SetFlow.step(exercises, index, s.currentSetNo, by);
  }

  /// With this exercise done, the next set left in the session, if any.
  static SetPlace? nextLeft(LiveSessionState s) {
    final exercises = s.exercises;
    if (exercises.isEmpty) return null;
    return SetFlow.pendingFrom(
      exercises,
      s.exerciseIndex.clamp(0, exercises.length - 1),
    );
  }

  /// [s] having left exercise [from] for [place], or no set when it's null.
  static LiveSessionState moveOn(
    LiveSessionState s, {
    required String from,
    required SetPlace? place,
  }) {
    final exercises = s.exercises;
    final currentSets = Map<String, int>.from(s.currentSets)..remove(from);
    if (place == null || place.exercise >= exercises.length) {
      return withDraft(s.copyWith(currentSets: currentSets));
    }
    currentSets[exercises[place.exercise].id] = place.setNo;
    return withDraft(
      s.copyWith(exerciseIndex: place.exercise, currentSets: currentSets),
    );
  }

  /// The open set's plans with the figures given, while it's still to do
  /// (FR-TRN-08): it keeps them as you move about the session, and the
  /// sets after it follow. Null, changing nothing, on a set already done.
  static SetPlans? planned(
    LiveSessionState s, {
    num? load,
    int? reps,
    num? meters,
    int? count,
    num? value,
    int? rest,
  }) {
    final entryId = s.exercise?.id;
    final setNo = s.currentSetNo;
    if (entryId == null || setNo == null || s.editingDone) return null;
    return s.plans.change(
      entryId,
      setNo,
      load: load,
      reps: reps,
      meters: meters,
      count: count,
      value: value,
      rest: rest,
    );
  }

  /// The open set's figures, ready to log: null while one its exercise
  /// records is missing (FR-TRN-40).
  static SetFigures? openFigures(LiveSessionState s) {
    final e = s.exercise;
    return e == null ? null : SetFigures.of(e, s.draft);
  }

  /// The body's weight last used in this session, if any.
  static num? lastBodyweight(LiveSessionState s) {
    for (final e in s.exercises) {
      for (final set in e.sets) {
        if (set.bodyweightUsed != null) return set.bodyweightUsed;
      }
    }
    return null;
  }

  /// Logs the open set and moves to the next (FR-TRN-08): the next set left
  /// in its exercise, the other exercise of a superset in turn, else the
  /// next exercise with a set left. [newId] names the set when it has no id
  /// yet; [bodyweight] is the body's weight known, if any.
  static LoggedSet? logSet(
    LiveSessionState s, {
    required String Function() newId,
    required DateTime at,
    num? bodyweight,
    int? heartRateAvg,
    int? heartRateMax,
  }) {
    final view = s.view;
    final e = s.exercise;
    final setNo = s.currentSetNo;
    final figures = openFigures(s);
    if (view == null || e == null || setNo == null || figures == null) {
      return null;
    }
    if (s.editingDone) return null;
    final id = s.currentSet?.id ?? newId();
    final known = bodyweight ?? lastBodyweight(s);
    final rest = s.draftRest ?? e.restSeconds;
    final restOff = s.draftRestOff;
    final updated = _logInto(
      view,
      e,
      setNo,
      id,
      figures,
      s.draft,
      bodyweight: known,
      // Off keeps the length for when it's back on, and records no rest.
      rest: restOff ? null : rest,
      restOff: restOff,
      at: at,
    );
    final op = TrainingOp.logSet(
      view['id']! as String,
      figures.logRequest(
        id: id,
        exercise: e,
        setNo: setNo,
        draft: s.draft,
        rest: rest,
        at: at,
        bodyweight: known,
        heartRateAvg: heartRateAvg,
        heartRateMax: heartRateMax,
      ),
    );
    final plans = s.plans.without(e.id, setNo);
    final next = moveOn(
      _afterLogging(s, updated, plans),
      from: e.id,
      place: SetFlow.afterLogging(
        workoutFromLocal(updated).exercises,
        s.exerciseIndex,
        setNo,
      ),
    );
    return (
      change: LiveChange(next, ops: [op], keepPlans: true),
      cue: cue(
        next,
        // The Rest tick off: no timer (FR-TRN-10).
        rest: restOff ? 0 : rest,
        setId: id,
        fallbackName: e.name,
        done: _lastOfSession(next, e, setNo),
      ),
    );
  }

  /// Whether set [setNo] of [e] was the last of the session, so no rest
  /// follows it: the session is done.
  static bool _lastOfSession(LiveSessionState s, ExerciseView e, int setNo) =>
      e.id == s.workout?.exercises.lastOrNull?.id && setNo >= (e.sets.length);

  /// [s] with [view] and [plans] after a set is logged or corrected: the
  /// next set starts as a working set, with no effort given.
  static LiveSessionState _afterLogging(
    LiveSessionState s,
    Map<String, Object?> view,
    SetPlans plans,
  ) => s.copyWith(
    view: view,
    plans: plans,
    draft: s.draft.copyWith(kind: 'WORKING').withRpe(null),
  );

  /// [view] with set [setNo] of [e] done at [figures].
  static Map<String, Object?> _logInto(
    Map<String, Object?> view,
    ExerciseView e,
    int setNo,
    String setId,
    SetFigures figures,
    SetDraft draft, {
    required num? bodyweight,
    required int? rest,
    bool restOff = false,
    required DateTime at,
  }) => OverviewMath.logSet(
    view,
    entryId: e.id,
    setNo: setNo,
    setId: setId,
    entered: figures.loadEntered,
    unit: unitOf(e),
    reps: figures.reps,
    seconds: figures.seconds,
    meters: figures.meters,
    count: figures.count,
    value: figures.value,
    kind: draft.kind,
    rpe: draft.rpe,
    bodyweight: bodyweight,
    rest: rest,
    restOff: restOff,
    at: at,
  );

  /// What to rest for after set [setId], naming the set now open in [s].
  static RestCue cue(
    LiveSessionState s, {
    required int rest,
    required String setId,
    required String fallbackName,
    required bool done,
  }) {
    final nextExercise = s.exercise;
    final nextSet = s.currentSetNo;
    final nextRow = nextExercise?.sets
        .where((x) => x.setNo == nextSet)
        .firstOrNull;
    final open = !done && nextRow != null && nextSet != null;
    final name = nextExercise?.name ?? fallbackName;
    if (!open) {
      return RestCue(
        seconds: rest,
        setId: setId,
        exerciseName: name,
        nextLabel: null,
      );
    }
    final unit = unitOf(nextExercise);
    final weighed = isWeightAndReps(quantitiesOf(nextExercise));
    final load = _label(suggestedLoad(nextRow, unit));
    final reps = nextRow.suggestion?.reps ?? '–';
    return RestCue(
      seconds: rest,
      setId: setId,
      exerciseName: name,
      nextSetNo: nextSet,
      nextFigures: weighed ? '$load × $reps' : null,
      nextLabel: weighed
          ? '$nextSet · $load ${unit.json.toLowerCase()} × $reps'
          : '$nextSet',
    );
  }

  static String _label(num? load) {
    if (load == null) return '–';
    return load == load.roundToDouble()
        ? load.round().toString()
        : load.toString();
  }

  /// Whether [row] of [exercise] can be logged from its tick (FR-TRN-08): a
  /// set still to do, of an exercise measured in weight and reps, with a
  /// target to log.
  static bool canTick(ExerciseView exercise, SetView row) =>
      row.done != true &&
      isWeightAndReps(quantitiesOf(exercise)) &&
      row.suggestion?.load != null &&
      row.suggestion?.reps != null;

  /// Logs set [setNo] of the exercise on screen as its row shows it, from
  /// its tick (FR-TRN-08), as Complete set would. When it wasn't the set
  /// open, the screen goes back to the set you were up to while that's
  /// still to do, and the rest names it.
  static LoggedSet? tickSet(
    LiveSessionState s,
    int setNo, {
    required String Function() newId,
    required DateTime at,
    num? bodyweight,
  }) {
    final e = s.exercise;
    final row = e?.sets.where((x) => x.setNo == setNo).firstOrNull;
    if (e == null || row == null || !canTick(e, row)) return null;
    LoggedSet? log(LiveSessionState from) =>
        logSet(from, newId: newId, at: at, bodyweight: bodyweight);
    final open = s.currentSetNo;
    if (open == setNo) return log(s);
    final selected = selectSet(s, setNo);
    if (openFigures(selected) == null || selected.editingDone) return null;
    final logged = log(selected);
    if (logged == null || open == null) return logged;
    final back = (exercise: s.exerciseIndex, setNo: open);
    if (!_stillToDo(logged.change.state, back)) return logged;
    final moved = goTo(logged.change.state, back);
    return (
      change: LiveChange(moved, ops: logged.change.ops, keepPlans: true),
      cue: cue(
        moved,
        rest: logged.cue.seconds,
        setId: logged.cue.setId!,
        fallbackName: e.name,
        done: logged.cue.nextLabel == null,
      ),
    );
  }

  /// Whether set [place] is there in [s] and still to do.
  static bool _stillToDo(LiveSessionState s, SetPlace place) {
    final exercises = s.exercises;
    return place.exercise < exercises.length &&
        exercises[place.exercise].sets.any(
              (x) => x.setNo == place.setNo && x.done != true,
            ) ==
            true;
  }

  /// Saves changes to the open set when it was already logged (FR-TRN-08):
  /// its weight, reps, kind and rest. Its time stays (else [now]), no rest
  /// timer starts, and the screen goes back to the set you were up to.
  static LiveChange? saveSet(
    LiveSessionState s, {
    required DateTime now,
    num? bodyweight,
  }) {
    final view = s.view;
    final e = s.exercise;
    final row = s.currentSet;
    final setNo = s.currentSetNo;
    final figures = openFigures(s);
    if (view == null || e == null || row == null || setNo == null) return null;
    final setId = row.id;
    if (setId == null || row.done != true || figures == null) return null;
    final rest = s.restTouched ? s.draftRest : null;
    final updated = _logInto(
      view,
      e,
      setNo,
      setId,
      figures,
      s.draft,
      bodyweight: row.bodyweightUsed ?? bodyweight ?? lastBodyweight(s),
      rest: rest ?? row.restSeconds,
      at: row.completedAt ?? now,
    );
    final op = TrainingOp.updateSet(
      setId,
      figures.updateRequest(s.draft, rest: rest),
    );
    final after = s.copyWith(
      view: updated,
      draft: s.draft.copyWith(kind: 'WORKING').withRpe(null),
    );
    return LiveChange(
      moveOn(after, from: e.id, place: _backTo(after)),
      ops: [op],
    );
  }

  /// Where to go after correcting a set: the set you were up to while it's
  /// still to do, else the next set left.
  static SetPlace? _backTo(LiveSessionState s) {
    final up = s.upNext;
    if (up != null && _stillToDo(s, up)) return up;
    final exercises = s.exercises;
    return SetFlow.pendingFrom(
      exercises,
      s.exerciseIndex.clamp(0, exercises.length - 1),
    );
  }

  /// Adds a set to the exercise on screen and opens it (FR-TRN-12). Null
  /// when it has the most sets already.
  static LiveChange? addSet(LiveSessionState s) {
    final view = s.view;
    final e = s.exercise;
    if (view == null || e == null) return null;
    final planned = (e.sets.length) + 1;
    if (planned > 12) return null;
    final copy = _copy(view);
    final exercise = _entry(copy, e.id);
    exercise['plannedSets'] = planned;
    (exercise['sets']! as List).add({
      'setNo': planned,
      'done': false,
      'notes': '',
    });
    OverviewMath.cascadeRests(exercise);
    copy['setsPlanned'] = (copy['setsPlanned'] as int? ?? 0) + 1;
    return LiveChange(
      withDraft(
        s.copyWith(view: copy, currentSets: {...s.currentSets, e.id: planned}),
      ),
      ops: [
        TrainingOp.updateExercise(
          view['id']! as String,
          e.id,
          UpdateWorkoutExerciseRequest(plannedSets: planned),
        ),
      ],
    );
  }

  /// "Do again" (FR-TRN-12): a new set at the end of the exercise with the
  /// open set's weight, reps and kind, opened ready to log. The new set
  /// keeps those figures as you move about (FR-TRN-08).
  static LiveChange? repeatSet(LiveSessionState s) {
    final d = s.draft;
    if (s.currentSet == null || openFigures(s) == null) return null;
    final added = addSet(s);
    if (added == null) return null;
    final opened = added.state.copyWith(
      draft: added.state.draft.copyWith(
        load: d.load,
        reps: d.reps,
        seconds: d.seconds,
        meters: d.meters,
        count: d.count,
        value: d.value,
        kind: d.kind,
        touched: true,
      ),
    );
    final plans = planned(
      opened,
      load: d.load,
      reps: d.reps,
      meters: d.meters,
      count: d.count,
      value: d.value,
    );
    return LiveChange(
      opened.copyWith(plans: plans),
      ops: added.ops,
      keepPlans: plans != null,
    );
  }

  /// Whether warm-ups can be added before the working sets of [exercise]
  /// (FR-TRN-20): none of its sets is done yet, it has none planned, and
  /// there's room for [count] more sets.
  static bool canAddWarmups(ExerciseView exercise, int count) =>
      count > 0 &&
      isWeightAndReps(quantitiesOf(exercise)) &&
      (exercise.warmupSets) == 0 &&
      !(exercise.sets).any((x) => x.done == true) &&
      (exercise.sets.length) + count <= 12;

  /// Adds [sets] as warm-ups before the working sets of the exercise on
  /// screen (FR-TRN-20), each planned at its weight and reps, and opens the
  /// first. The working sets keep their plans and stay lined up with last
  /// time's.
  static LiveChange? addWarmups(
    LiveSessionState s,
    List<({num load, int reps})> sets,
  ) {
    final view = s.view;
    final e = s.exercise;
    final entryId = e?.id;
    if (view == null || e == null || entryId == null) return null;
    if (!canAddWarmups(e, sets.length)) return null;
    final n = sets.length;
    final copy = _copy(view);
    final exercise = _entry(copy, entryId);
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
    var plans = s.plans.shifted(entryId, n);
    for (var i = 0; i < n; i++) {
      plans = plans.change(
        entryId,
        i + 1,
        load: sets[i].load,
        reps: sets[i].reps,
      );
    }
    return LiveChange(
      withDraft(
        s.copyWith(
          view: copy,
          plans: plans,
          currentSets: {...s.currentSets, entryId: 1},
        ),
      ),
      ops: [
        TrainingOp.updateExercise(
          view['id']! as String,
          entryId,
          UpdateWorkoutExerciseRequest(plannedSets: planned, warmupSets: n),
        ),
      ],
      keepPlans: true,
    );
  }

  /// Adds [item] to this session only, at the end, as entry [entryId], and
  /// shows it (FR-TRN-28). The server's view, with suggestions and the sets
  /// it has learned for the exercise, replaces it once it's there.
  static LiveChange? addExercise(
    LiveSessionState s,
    ExerciseItem item,
    String entryId,
  ) {
    final view = s.view;
    final exerciseId = item.id;
    if (view == null) return null;
    final copy = _copy(view);
    final exercises = (copy['exercises'] as List?) ?? <Object?>[];
    if (exercises.length >= 50) return null;
    const sets = 3;
    exercises.add(_unplannedEntry(item, entryId, exercises.length, sets));
    copy['exercises'] = exercises;
    copy['setsPlanned'] = (copy['setsPlanned'] as int? ?? 0) + sets;
    return LiveChange(
      withDraft(s.copyWith(view: copy, exerciseIndex: exercises.length - 1)),
      ops: [
        TrainingOp.addExercise(
          view['id']! as String,
          AddWorkoutExerciseRequest(id: entryId, exerciseId: exerciseId),
        ),
      ],
    );
  }

  static Map<String, Object?> _unplannedEntry(
    ExerciseItem item,
    String entryId,
    int ord,
    int sets,
  ) => {
    'id': entryId,
    'exerciseId': item.id,
    'name': item.name,
    'ord': ord,
    'plannedSets': sets,
    'setsDone': 0,
    'repMin': 8,
    'repMax': 12,
    'restSeconds': item.defaultRestSeconds,
    'unplanned': true,
    'equipment': item.equipment.value,
    'weightRule': item.weightRule.value,
    'weightStep': item.weightStep,
    'weightUnit': item.weightUnit.value,
    'notes': item.notes,
    // What its sets record, so it shows the right controls at once.
    if (item.records case final records when records.isNotEmpty)
      'records': [for (final r in records) r.value],
    'unit': ?item.unit,
    'sets': [
      for (var n = 1; n <= sets; n++) {'setNo': n, 'done': false, 'notes': ''},
    ],
  };

  /// How hard logged set [setId] was, as RPE (FR-TRN-12), given after it.
  static LiveChange? recordEffort(LiveSessionState s, String setId, num rpe) {
    final view = s.view;
    if (view == null) return null;
    final copy = _copy(view);
    final found = _setById(copy, setId);
    if (found == null || found.row['done'] != true) return null;
    found.row['rpe'] = rpe;
    return LiveChange(
      s.copyWith(view: copy),
      ops: [TrainingOp.updateSet(setId, UpdateSetRequest(rpe: rpe))],
    );
  }

  /// Logged set [setId]'s rest becomes [seconds] (FR-TRN-27), and the sets
  /// after it follow. The open set's rest follows too, unless it was
  /// changed by hand.
  static LiveChange? recordRest(LiveSessionState s, String setId, int seconds) {
    final view = s.view;
    if (view == null) return null;
    final rest = seconds.clamp(0, maxRest);
    final copy = _copy(view);
    final found = _setById(copy, setId);
    if (found == null || found.row['done'] != true) return null;
    found.row['restSeconds'] = rest;
    OverviewMath.cascadeRests(found.exercise);
    var next = s.copyWith(view: copy);
    if (!next.restTouched) {
      if (next.currentSet?.restSeconds case final open?) {
        next = next.copyWith(draft: next.draft.copyWith(rest: open));
      }
    }
    return LiveChange(
      next,
      ops: [
        TrainingOp.updateSet(setId, UpdateSetRequest(restSecondsActual: rest)),
      ],
      replace: true,
    );
  }

  /// The session's notes (what it was spent on, or anything to remember),
  /// in place of a change to them still waiting to go. Null when unchanged.
  static LiveChange? setNotes(LiveSessionState s, String notes) {
    final view = s.view;
    if (view == null || (view['notes'] ?? '') == notes) return null;
    return LiveChange(
      s.copyWith(view: {...view, 'notes': notes}),
      ops: [
        TrainingOp.updateWorkout(
          view['id']! as String,
          UpdateWorkoutRequest(notes: notes),
        ),
      ],
      replace: true,
    );
  }

  /// An exercise's own note (FR-TRN-08): the library's, so it carries to
  /// every session and the exercise's page.
  static LiveChange? setExerciseNote(
    LiveSessionState s,
    String exerciseId,
    String note,
  ) {
    final text = note.trim();
    return _libraryChange(
      s,
      exerciseId,
      'notes',
      text,
      UpdateExerciseRequest(notes: text),
    );
  }

  /// The bar exercise [exerciseId] is loaded on, for the plate calculator
  /// (FR-TRN-20), in the exercise's unit.
  static LiveChange? setBarLoad(
    LiveSessionState s,
    String exerciseId,
    num bar,
  ) => _libraryChange(
    s,
    exerciseId,
    'barLoad',
    bar,
    UpdateExerciseRequest(barLoad: bar),
  );

  static LiveChange? _libraryChange(
    LiveSessionState s,
    String exerciseId,
    String key,
    Object value,
    UpdateExerciseRequest request,
  ) {
    final view = s.view;
    if (view == null) return null;
    final copy = Map<String, Object?>.from(view);
    copy['exercises'] = [
      for (final x
          in (view['exercises'] as List? ?? const [])
              .cast<Map<String, Object?>>())
        x['exerciseId'] == exerciseId ? {...x, key: value} : x,
    ];
    return LiveChange(
      s.copyWith(view: copy),
      ops: [TrainingOp.updateLibraryExercise(exerciseId, request)],
    );
  }

  /// A session started with no connection (FR-TRN-15): [preview], the
  /// template's preview kept on the phone, as session [id] started at
  /// [startedAt], its entries named [exerciseIds].
  static Map<String, Object?> startedFrom(
    Map<String, Object?> preview, {
    required String id,
    required DateTime startedAt,
    required List<String> exerciseIds,
  }) {
    final view = _copy(preview);
    view['id'] = id;
    view['startedAt'] = startedAt.toIso8601String();
    view['status'] = 'ACTIVE';
    final exercises = (view['exercises']! as List).cast<Map<String, Object?>>();
    for (var i = 0; i < exercises.length; i++) {
      exercises[i]['id'] = exerciseIds[i];
    }
    return view;
  }

  static Map<String, Object?> _copy(Map<String, Object?> view) =>
      (jsonDecode(jsonEncode(view)) as Map).cast<String, Object?>();

  /// Entry [entryId] of the session [view].
  static Map<String, Object?> _entry(Map<String, Object?> view, String? id) =>
      (view['exercises']! as List).cast<Map<String, Object?>>().firstWhere(
        (x) => x['id'] == id,
      );

  /// Set [setId]'s row in [view], with the entry it's in; the last one when
  /// the id is there twice.
  static ({Map<String, Object?> row, Map<String, Object?> exercise})? _setById(
    Map<String, Object?> view,
    String setId,
  ) {
    ({Map<String, Object?> row, Map<String, Object?> exercise})? found;
    for (final e in (view['exercises']! as List).cast<Map<String, Object?>>()) {
      for (final s in (e['sets']! as List).cast<Map<String, Object?>>()) {
        if (s['id'] == setId) found = (row: s, exercise: e);
      }
    }
    return found;
  }
}
