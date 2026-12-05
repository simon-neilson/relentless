import 'local_workout.dart';
import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import 'set_flow.dart';
import 'set_plans.dart';

/// The open set's figures as the person is about to log them: the
/// suggestion until touched.
class SetDraft {
  const SetDraft({
    this.load,
    this.reps,
    this.seconds,
    this.meters,
    this.count,
    this.value,
    this.rest,
    this.restOff = false,
    this.restTouched = false,
    this.touched = false,
    this.kind = 'WORKING',
    this.rpe,
  });

  /// The current set's weight and reps.
  final num? load;
  final int? reps;

  /// The current set's other quantities (FR-TRN-40), where its exercise
  /// records them: a time, a distance, a count or a number.
  final int? seconds;
  final num? meters;
  final int? count;
  final num? value;

  /// The rest after the current set, in seconds (FR-TRN-27): what was used
  /// after that set last time until changed.
  final int? rest;

  /// The open set's Rest tick is off: no timer after it, and no rest
  /// recorded (FR-TRN-10). From its row until changed.
  final bool restOff;

  /// The rest was changed by hand, so a refresh from the server keeps it.
  final bool restTouched;
  final bool touched;
  final String kind;

  /// How hard the open set was, as RPE (FR-TRN-12); null when not given.
  final num? rpe;

  /// With each figure given in place of its own; the rest are kept.
  SetDraft copyWith({
    num? load,
    int? reps,
    int? seconds,
    num? meters,
    int? count,
    num? value,
    int? rest,
    bool? restOff,
    bool? restTouched,
    bool? touched,
    String? kind,
  }) => SetDraft(
    load: load ?? this.load,
    reps: reps ?? this.reps,
    seconds: seconds ?? this.seconds,
    meters: meters ?? this.meters,
    count: count ?? this.count,
    value: value ?? this.value,
    rest: rest ?? this.rest,
    restOff: restOff ?? this.restOff,
    restTouched: restTouched ?? this.restTouched,
    touched: touched ?? this.touched,
    kind: kind ?? this.kind,
    rpe: rpe,
  );

  /// With its effort set to [rpe], or taken off when null.
  SetDraft withRpe(num? rpe) => SetDraft(
    load: load,
    reps: reps,
    seconds: seconds,
    meters: meters,
    count: count,
    value: value,
    rest: rest,
    restOff: restOff,
    restTouched: restTouched,
    touched: touched,
    kind: kind,
    rpe: rpe,
  );

  /// With [other]'s rest and Rest tick, changed by hand.
  SetDraft restFrom(SetDraft other) => SetDraft(
    load: load,
    reps: reps,
    seconds: seconds,
    meters: meters,
    count: count,
    value: value,
    rest: other.rest,
    restOff: other.restOff,
    restTouched: true,
    touched: touched,
    kind: kind,
    rpe: rpe,
  );

  /// With no set open: no figures, untouched. The Rest tick and kind stay.
  SetDraft cleared() => SetDraft(restOff: restOff, kind: kind);
}

/// The session under way, as the live screen shows it.
class LiveSessionState {
  const LiveSessionState({
    this.view,
    this.pending = 0,
    this.offline = false,
    this.error,
    this.exerciseIndex = 0,
    this.currentSets = const {},
    this.draft = const SetDraft(),
    this.busy = false,
    this.syncing = false,
    this.upNext,
    this.plans = const SetPlans(),
  });

  /// The overview, as the API's `WorkoutView` JSON with any local changes.
  /// It stays JSON because it is what the phone keeps and the server sends;
  /// [workout] is the same session typed.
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

  /// The open set's figures, ready to log.
  final SetDraft draft;
  final bool busy;

  /// Changes are on their way to the server now.
  final bool syncing;

  /// The last set still to do that was open: where to go back to after
  /// correcting a set already logged.
  final SetPlace? upNext;

  /// Sets still to do whose figures were changed by hand (FR-TRN-08): kept
  /// as you move between sets and exercises.
  final SetPlans plans;

  num? get draftLoad => draft.load;
  int? get draftReps => draft.reps;
  int? get draftSeconds => draft.seconds;
  num? get draftMeters => draft.meters;
  int? get draftCount => draft.count;
  num? get draftValue => draft.value;
  int? get draftRest => draft.rest;
  bool get draftRestOff => draft.restOff;
  bool get restTouched => draft.restTouched;
  bool get touched => draft.touched;
  String get draftKind => draft.kind;
  num? get draftRpe => draft.rpe;

  /// The session's id, once there is one.
  String? get id => view?['id'] as String?;

  /// The session as shown: the server's, with the sets still to do as
  /// planned.
  WorkoutView? get workout =>
      view == null ? null : workoutFromLocal(plans.apply(view!));

  /// The exercises shown, none when there's no session.
  List<ExerciseView> get exercises =>
      workout?.exercises ?? const <ExerciseView>[];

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
    return exercise?.sets.where((s) => s.setNo == setNo).firstOrNull;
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
    SetDraft? draft,
    bool? busy,
    bool? syncing,
    SetPlace? upNext,
    SetPlans? plans,
  }) => LiveSessionState(
    view: view ?? this.view,
    pending: pending ?? this.pending,
    offline: offline ?? this.offline,
    error: clearError ? null : error ?? this.error,
    exerciseIndex: exerciseIndex ?? this.exerciseIndex,
    currentSets: currentSets ?? this.currentSets,
    draft: draft ?? this.draft,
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

/// What the watch app measured over a session (FR-WATCH-08); each null when
/// it measured none.
typedef WornMeasure = ({int? kcal, int? heartRateAvg, int? heartRateMax});
