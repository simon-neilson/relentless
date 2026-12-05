import 'local_workout.dart';

import 'dart:async';
import 'dart:convert';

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
import 'training_ids.dart';
import 'training_op.dart';
import 'training_outbox.dart';
import 'live_changes.dart';
import 'live_draft.dart';
import 'live_state.dart';
import 'training_providers.dart';

export 'live_state.dart';

final liveSessionProvider =
    NotifierProvider<LiveSessionController, LiveSessionState>(
      LiveSessionController.new,
    );

/// Runs the session under way (FR-TRN-08 to FR-TRN-12, FR-TRN-15): changes
/// show at once, are kept on the phone, and reach the server in order when it
/// can be reached.
class LiveSessionController extends Notifier<LiveSessionState> {
  Future<void>? _flushing;

  /// Why a session can't be opened or finished: the server hasn't got it,
  /// so it has gone from the phone too.
  static const gone = ApiProblem(
    kind: ApiProblemKind.refused,
    status: 404,
    reason: 'SESSION_GONE',
  );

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
    return withDraft(initial);
  }

  /// Opens a session: the copy on the phone straight away, then the server's.
  Future<void> open(String workoutId) async {
    if (state.view?['id'] != workoutId) {
      state = withDraft(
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
      if (problem.notFound) {
        // Discarded or removed elsewhere, or it never reached the server:
        // the phone lets it go rather than offer it for ever.
        _gone(workoutId, error: gone);
        return;
      }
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
      // No connection or trouble on the server: it starts on the phone and
      // the start goes with what follows (D80).
      if (preview == null ||
          ApiProblem.from(error).queued != QueuedAnswer.retry) {
        rethrow;
      }
    }
    final startedAt = ref.read(clockProvider)().toUtc();
    final view = LiveChanges.startedFrom(
      preview,
      id: id,
      startedAt: startedAt,
      exerciseIds: exerciseIds!,
    );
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
  void addExercise(ExerciseItem item) =>
      _apply(LiveChanges.addExercise(state, item, TrainingIds.next()));

  void selectExercise(int index) =>
      state = LiveChanges.selectExercise(state, index);

  void selectSet(int setNo) => state = LiveChanges.selectSet(state, setNo);

  /// Opens set [place] (FR-TRN-08).
  void goTo(SetPlace place) => state = LiveChanges.goTo(state, place);

  /// Where Previous ([by] −1) or Next ([by] 1) goes: every set in turn,
  /// crossing into the exercise before or after. Null at either end.
  SetPlace? stepTarget(int by) => LiveChanges.stepTarget(state, by);

  /// The previous or next set, crossing into the neighbouring exercise.
  void moveSet(int by) {
    if (stepTarget(by) case final place?) goTo(place);
  }

  /// With this exercise done, the next set left in the session, if any.
  SetPlace? get nextLeft => LiveChanges.nextLeft(state);

  void setLoad(num load) {
    final next = load < 0 ? 0 : load;
    _touch(state.draft.copyWith(load: next), _planned(load: next));
  }

  void setReps(int reps) {
    final next = reps < 0 ? 0 : reps;
    _touch(state.draft.copyWith(reps: next), _planned(reps: next));
  }

  void setSeconds(int seconds) =>
      _touch(state.draft.copyWith(seconds: seconds.clamp(0, 86400)), null);

  void setMeters(num meters) {
    final next = meters.clamp(0, 1000000);
    _touch(state.draft.copyWith(meters: next), _planned(meters: next));
  }

  void setCount(int count) {
    final next = count.clamp(0, 100000);
    _touch(state.draft.copyWith(count: next), _planned(count: next));
  }

  void setValue(num value) =>
      _touch(state.draft.copyWith(value: value), _planned(value: value));

  /// [draft] changed by hand, with the open set's plans as [plans] when
  /// they changed.
  void _touch(SetDraft draft, SetPlans? plans) => state = state.copyWith(
    draft: draft.copyWith(touched: true),
    plans: plans,
  );

  /// With the open set, while it's still to do, planned at the figure given
  /// (FR-TRN-08), kept on the phone. Null, changing nothing, on a set
  /// already done.
  SetPlans? _planned({
    num? load,
    int? reps,
    num? meters,
    int? count,
    num? value,
    int? rest,
  }) {
    final plans = LiveChanges.planned(
      state,
      load: load,
      reps: reps,
      meters: meters,
      count: count,
      value: value,
      rest: rest,
    );
    if (plans != null) _savePlans(plans);
    return plans;
  }

  /// Whether the open set has every figure its exercise records.
  bool get ready => LiveChanges.openFigures(state) != null;

  /// Moves the weight by the exercise's step, or the reps by one (FR-TRN-08).
  void stepLoad(int direction) {
    final step = state.exercise?.weightStep ?? 2.5;
    final next = ((state.draftLoad ?? 0) + direction * step) * 100;
    setLoad(next.round() / 100);
  }

  void stepReps(int direction) => setReps((state.draftReps ?? 0) + direction);

  /// The rest after the current set moves by 15 s (FR-TRN-27).
  void stepRest(int direction) =>
      setRest((state.draftRest ?? 0) + direction * restStep);

  /// The open set's rest, in seconds, as the watch sets it (FR-WATCH-05).
  void setRest(int seconds) {
    final next = seconds.clamp(0, maxRest);
    state = state.copyWith(
      draft: state.draft.copyWith(rest: next, restTouched: true),
      plans: _planned(rest: next),
    );
  }

  /// The open set's Rest tick (FR-TRN-10): off, the set goes straight on
  /// to the next with no timer. Logging it carries it on to the sets after.
  void setRestOff(bool off) => state = state.copyWith(
    draft: state.draft.copyWith(restOff: off, restTouched: true),
  );

  static const restStep = LiveChanges.restStep;
  static const maxRest = LiveChanges.maxRest;

  /// How hard a logged set was, as RPE (FR-TRN-12), given after it: the
  /// watch asks over the rest that follows it (FR-WATCH-06).
  void recordEffort(String setId, num rpe) =>
      _apply(LiveChanges.recordEffort(state, setId, rpe));

  /// The rest timer after a set was changed (−15 s, +15 s): that set's rest
  /// becomes the new length, so next time starts from it (FR-TRN-27).
  void recordRest(String setId, int seconds) =>
      _apply(LiveChanges.recordRest(state, setId, seconds));

  void setKind(String kind) =>
      state = state.copyWith(draft: state.draft.copyWith(kind: kind));

  /// The open set's effort, as RPE, or null to take it off (FR-TRN-12).
  void setRpe(num? rpe) =>
      state = state.copyWith(draft: state.draft.withRpe(rpe));

  /// The session's notes: what it was spent on, or anything to remember.
  /// Kept at once, and sent with the session's other changes; a change to
  /// them still waiting to go is replaced, not added to.
  void setNotes(String notes) => _apply(LiveChanges.setNotes(state, notes));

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
  }) => _logged(
    LiveChanges.logSet(
      state,
      newId: () => setId ?? TrainingIds.next(),
      at: at ?? ref.read(clockProvider)(),
      bodyweight: bodyweight,
      heartRateAvg: heartRateAvg,
      heartRateMax: heartRateMax,
    ),
  );

  /// Carries out a set logged, and gives what to rest for.
  RestCue? _logged(LoggedSet? logged) {
    if (logged == null) return null;
    _apply(logged.change);
    return logged.cue;
  }

  /// Whether set [row] of [exercise] can be logged from its row's tick
  /// (FR-TRN-08): a set still to do, of an exercise measured in weight and
  /// reps, with a target to log.
  bool canTick(ExerciseView exercise, SetView row) =>
      LiveChanges.canTick(exercise, row);

  /// Logs set [setNo] of the exercise on screen as its row shows it, from
  /// its tick (FR-TRN-08), as Complete set would. When it wasn't the set
  /// open, the screen goes back to the set you were up to while that's
  /// still to do, and the rest names it.
  RestCue? tickSet(int setNo, {num? bodyweight}) => _logged(
    LiveChanges.tickSet(
      state,
      setNo,
      newId: TrainingIds.next,
      at: ref.read(clockProvider)(),
      bodyweight: bodyweight,
    ),
  );

  /// Changes an exercise's own note (FR-TRN-08): the library's, so it
  /// carries to every session and the exercise's page. Queued like a set,
  /// so it works offline.
  void setExerciseNote(String exerciseId, String note) =>
      _apply(LiveChanges.setExerciseNote(state, exerciseId, note));

  /// Sets the bar exercise [exerciseId] is loaded on, for the plate
  /// calculator (FR-TRN-20), in the exercise's unit. Queued like a set.
  void setBarLoad(String exerciseId, num bar) =>
      _apply(LiveChanges.setBarLoad(state, exerciseId, bar));

  /// Whether warm-ups can be added before the working sets of [exercise]
  /// (FR-TRN-20): none of its sets is done yet, it has none planned, and
  /// there's room for [count] more sets.
  bool canAddWarmups(ExerciseView exercise, int count) =>
      LiveChanges.canAddWarmups(exercise, count);

  /// Adds [sets] as warm-ups before the working sets of the exercise on
  /// screen (FR-TRN-20), each planned at its weight and reps, and opens the
  /// first. The working sets keep their plans and stay lined up with last
  /// time's.
  bool addWarmups(List<({num load, int reps})> sets) =>
      _apply(LiveChanges.addWarmups(state, sets));

  /// Saves changes to the open set when it was already logged (FR-TRN-08):
  /// its weight, reps, kind and rest. Its time stays, no rest timer starts,
  /// and the screen goes back to the set you were up to.
  bool saveSet({num? bodyweight}) => _apply(
    LiveChanges.saveSet(
      state,
      now: ref.read(clockProvider)(),
      bodyweight: bodyweight,
    ),
  );

  /// "Do again" (FR-TRN-12): a new set at the end of the exercise with the
  /// open set's weight, reps and kind, opened ready to log.
  void repeatSet() => _apply(LiveChanges.repeatSet(state));

  /// Adds a set to the exercise on screen and opens it (FR-TRN-12). False
  /// when it has the most sets already.
  bool addSet() => _apply(LiveChanges.addSet(state));

  /// Carries out [change]: queues what it sends, keeps its plans and the
  /// session on the phone, shows it and sends it. False when there's no
  /// change to make.
  bool _apply(LiveChange? change) {
    if (change == null) return false;
    var pending = state.pending;
    for (final op in change.ops) {
      pending = change.replace
          ? _box.replaceOrAdd(op, sending: _flushing != null)
          : _box.add(op);
    }
    if (change.keepPlans) _savePlans(change.state.plans);
    state = change.state.copyWith(pending: pending);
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
    final box = _box;
    if (box.read().isEmpty) return;
    state = state.copyWith(syncing: true);
    final OutboxRun run;
    try {
      run = await box.send(
        ref.read(dioProvider),
        versions: setVersions(state.view),
        sent: (waiting) => state = state.copyWith(pending: waiting),
        refused: (problem) => state = state.copyWith(error: problem),
      );
      if (run.waitingWith case final waiting?) {
        // Waiting is normal, never an error (NFR-UX-06): the changes go
        // again when the connection or the server is back.
        state = state.copyWith(offline: run.offline, pending: waiting);
      }
    } finally {
      if (ref.mounted) state = state.copyWith(syncing: false);
    }
    if (!ref.mounted) return;
    if (box.read().isEmpty) state = state.copyWith(offline: false, pending: 0);
    // Only the session on screen takes the server's view; one finished
    // offline has gone from here already.
    if (run.latest case final view? when view['id'] == state.view?['id']) {
      _show(view, keepPlace: true);
    }
    if (run.finished.isNotEmpty) await _finishedOnServer(run.finished);
    // A change was let go, so what's on screen may show something the
    // server never took: read the session again, once nothing waits.
    if (run.reload && ref.mounted && box.read().isEmpty) {
      if (state.view?['id'] case final String id) await _reread(id);
    }
  }

  /// Another device changed session [id], or the phone was away too long
  /// to know (FR-SYNC-03): it's read again, or let go if it was [deleted]
  /// there. Changes still waiting here go first: the server answers those,
  /// and the session is read again after (FR-SYNC-01).
  Future<void> changedElsewhere(String id, {bool deleted = false}) async {
    if (state.view?['id'] != id || _box.read().isNotEmpty) return;
    if (deleted) {
      _gone(id, error: gone);
      return;
    }
    await _reread(id);
  }

  /// Reads session [id] again and shows the server's copy, keeping the
  /// place. If the server hasn't got it, it goes from the phone as on
  /// opening; any other failure leaves what's shown.
  Future<void> _reread(String id) async {
    try {
      final fresh = await ref
          .read(apiProvider)
          .training
          .getWorkoutsById(id: id);
      if (ref.mounted && state.view?['id'] == id) {
        _show(fresh.toJson(), keepPlace: true);
      }
    } on Object catch (error) {
      if (ref.mounted && ApiProblem.from(error).notFound) {
        _gone(id, error: gone);
      }
    }
  }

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
          final problem = ApiProblem.from(error);
          // The server hasn't got it, so there's nothing to finish: it goes
          // from the phone too, and nothing is made in its place (FR-TRN-45).
          if (problem.notFound) {
            _gone(id);
            throw gone;
          }
          // Otherwise it finishes on the phone and the finish waits, as
          // with no connection (D80).
          if (problem.queued != QueuedAnswer.retry) rethrow;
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
      return workoutFromLocal(finished);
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
    if (neverSent) return _gone(id);
    if (outbox.isEmpty) {
      try {
        await ref.read(apiProvider).training.deleteWorkoutsById(id: id);
        return _clear();
      } on Object catch (error) {
        final problem = ApiProblem.from(error);
        // Gone already, discarded on the watch or another device, say: what
        // was asked for is done.
        if (problem.notFound) return _gone(id);
        if (problem.queued != QueuedAnswer.retry) rethrow;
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
    state = withDraft(next, keepTouched: keepPlace);
    _cache();
  }

  /// After the open exercise's unit changed: the session from the server
  /// again, with the open set's figures in the new unit.
  Future<void> reloadForUnit() async {
    final id = state.view?['id'] as String?;
    if (id == null) return;
    state = state.copyWith(draft: state.draft.copyWith(touched: false));
    await open(id);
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

  /// The changes still to send (FR-TRN-15).
  TrainingOutbox get _box => TrainingOutbox(ref.read(deviceStoreProvider));

  List<TrainingOp> _outbox() => _box.read();

  void _saveOutbox(List<TrainingOp> outbox) => _box.save(outbox);

  void _enqueue(TrainingOp op) => state = state.copyWith(pending: _box.add(op));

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
    _ended(state.view?['id'] as String?);
    unawaited(store.remove(DeviceKeys.trainingSession));
    unawaited(store.remove(DeviceKeys.trainingOutbox));
    unawaited(store.remove(DeviceKeys.trainingPlans));
    state = const LiveSessionState();
  }

  /// Ends the session on the phone, keeping its changes still to send.
  void _clearSession({ApiProblem? error}) {
    final store = ref.read(deviceStoreProvider);
    _ended(state.view?['id'] as String?);
    unawaited(store.remove(DeviceKeys.trainingSession));
    unawaited(store.remove(DeviceKeys.trainingPlans));
    final pending = _outbox().length;
    state = LiveSessionState(
      pending: pending,
      offline: pending > 0,
      error: error,
    );
  }

  /// The server hasn't got session [id]: discarded on another device, or
  /// it never reached it. It goes from the phone with every change still
  /// waiting for it; other sessions' changes stay. [error] is shown with it.
  void _gone(String id, {ApiProblem? error}) {
    _saveOutbox([
      for (final op in _outbox())
        if (!op.isFor(id)) op,
    ]);
    if (state.view?['id'] == id) {
      _clearSession(error: error);
    } else {
      _ended(id);
      state = state.copyWith(pending: _outbox().length, error: error);
    }
  }

  /// Session [id] is no longer under way, so the Train tab and the watch
  /// stop offering to go back to it, and ask the server what's next.
  void _ended(String? id) {
    if (id == null) return;
    unawaited(
      TrainingCache.ended(ref.read(deviceStoreProvider), id).whenComplete(() {
        if (ref.mounted) ref.invalidate(nextSessionProvider);
      }),
    );
  }
}
