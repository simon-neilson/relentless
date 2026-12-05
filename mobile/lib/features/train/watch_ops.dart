import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../reminders/reminders.dart';
import 'live_session.dart';
import 'rest_timer.dart';
import 'session_kinds_providers.dart';
import 'session_notice_controller.dart';
import 'set_flow.dart';
import 'training_providers.dart';
import 'watch_messages.dart';
import 'watch_settings.dart';

/// The set an operation from the watch is about, found in the session.
typedef _Target = ({
  int index,
  ExerciseView exercise,
  int? setNo,
  SetView? row,
});

/// Applies the watch's operations to the session through the live session's
/// own code, exactly as taps on the phone, so the rules can't differ
/// (SPEC §8.9). Each operation's id is kept with its answer, so one sent
/// twice is answered the same and done once (FR-WATCH-09).
class WatchOps {
  WatchOps(this._ref);

  final Ref _ref;

  /// How many answered operations are kept to spot a repeat.
  static const kept = 200;

  LiveSessionController get _session => _ref.read(liveSessionProvider.notifier);
  LiveSessionState get _state => _ref.read(liveSessionProvider);

  /// The ids of the operations answered lately, the newest last.
  List<String> get answered {
    final ids = _answered().keys.toList();
    return ids.length > 50 ? ids.sublist(ids.length - 50) : ids;
  }

  /// Operations being applied now, so one the watch sends again while the
  /// first is still in hand (a start waiting on the server) is done once.
  final Map<String, Future<Map<String, Object?>>> _inHand = {};

  /// The answer to operation [json]: `{id, ok, problem?}`.
  Future<Map<String, Object?>> apply(Map<String, Object?> json) async {
    final op = WatchOp(json);
    final id = op.id;
    if (id is! String || id.isEmpty) {
      return const WatchAck('', WatchProblem.badOp).toJson();
    }
    final done = _answered();
    if (done[id] case final Map<String, Object?> before) return before;
    if (_inHand[id] case final running?) return running;
    final applying = _apply(id, op).then((ack) => ack.toJson());
    _inHand[id] = applying;
    try {
      final ack = await applying;
      // A version this phone doesn't speak is asked again, once it updates.
      if (ack['problem'] != WatchProblem.unsupported.wire) _keep(id, ack);
      return ack;
    } on Object catch (error) {
      // The rule every queue shares (D80): with no connection or trouble
      // on the server the watch keeps it and sends it again (FR-WATCH-09).
      // Otherwise sending it again would go the same way, so the watch
      // hears why and lets it go.
      final answer = ApiProblem.from(error).queued;
      if (answer == QueuedAnswer.retry) rethrow;
      final ack = WatchAck(id, WatchProblem.of(answer)).toJson();
      _keep(id, ack);
      return ack;
    } finally {
      _inHand.removeWhere((key, _) => key == id);
    }
  }

  Future<WatchAck> _apply(String id, WatchOp op) async {
    if (op.version case final v? when v > watchProtocolVersion) {
      return WatchAck(id, WatchProblem.unsupported);
    }
    if (op.name == WatchOpName.start) return _started(id, op);
    final workout = _state.workout;
    if (workout == null) return WatchAck(id, WatchProblem.noSession);
    // The watch is being used for this session, so it buzzes, not the phone.
    if (workout.id case final String using) {
      _ref.read(watchInUseProvider.notifier).using(using);
    }
    return switch (op.name) {
      WatchOpName.finish => _ending(id, op, workout, _finish),
      // Asked on the watch first, as on the phone: the session and its
      // sets go.
      WatchOpName.discard => _ending(
        id,
        op,
        workout,
        (_) => _session.discard(),
      ),
      _ => _onSet(id, op, workout),
    };
  }

  /// A start, and the watch in use for the session it started.
  Future<WatchAck> _started(String id, WatchOp op) async {
    final ack = await _start(id, op);
    if (op.workoutId case final String started when ack.ok) {
      _ref.read(watchInUseProvider.notifier).using(started);
    }
    return ack;
  }

  /// Ends [workout] with [end], when [op] is for it.
  Future<WatchAck> _ending(
    String id,
    WatchOp op,
    WorkoutView workout,
    Future<void> Function(WatchOp op) end,
  ) async {
    if (op.workoutId != workout.id) {
      return WatchAck(id, WatchProblem.noSession);
    }
    try {
      await end(op);
    } finally {
      _ended();
    }
    return WatchAck(id);
  }

  Future<void> _finish(WatchOp op) => _session.finish(
    worn: (
      kcal: op.kcal,
      heartRateAvg: op.heartRateAvg,
      heartRateMax: op.heartRateMax,
    ),
  );

  /// An operation on one set of [workout], once the set is found.
  WatchAck _onSet(String id, WatchOp op, WorkoutView workout) {
    final target = _target(op, workout);
    if (target == null) return WatchAck(id, WatchProblem.unknownSet);
    final handle = switch (op.name) {
      WatchOpName.goTo => _goTo,
      WatchOpName.log => _log,
      WatchOpName.fix => _fix,
      WatchOpName.save => _save,
      WatchOpName.rest => _rest,
      // Skipping ends the rest and changes nothing (FR-TRN-10).
      WatchOpName.skip => _skip,
      WatchOpName.effort => _effort,
      WatchOpName.addSet => _addSet,
      _ => null,
    };
    if (handle == null) return WatchAck(id, WatchProblem.unsupported);
    final problem = handle(op, target);
    return WatchAck(id, problem);
  }

  /// The set [op] is about: its exercise entry, and the set unless it adds
  /// one. Null when either isn't there.
  _Target? _target(WatchOp op, WorkoutView workout) {
    final exercises = workout.exercises ?? const <ExerciseView>[];
    final index = exercises.indexWhere((e) => e.id == op.entryId);
    if (index < 0) return null;
    final exercise = exercises[index];
    final setNo = op.setNo;
    if (setNo == null) {
      return op.name == WatchOpName.addSet
          ? (index: index, exercise: exercise, setNo: null, row: null)
          : null;
    }
    final row = exercise.sets?.where((s) => s.setNo == setNo).firstOrNull;
    if (row == null) return null;
    return (index: index, exercise: exercise, setNo: setNo, row: row);
  }

  static SetPlace _place(_Target t) => (exercise: t.index, setNo: t.setNo ?? 0);

  WatchProblem? _goTo(WatchOp op, _Target t) {
    _session.goTo(_place(t));
    return null;
  }

  /// Logged on the phone first: the first to reach it stands (FR-WATCH-09),
  /// and the watch offers its own as another set.
  WatchProblem? _log(WatchOp op, _Target t) {
    final row = t.row!;
    if (row.done == true) {
      return row.id == op.setId ? null : WatchProblem.loggedAlready;
    }
    _session.goTo(_place(t));
    _figures(op);
    _session.setKind(op.kind);
    _session.setRpe(op.rpe as num?);
    // The set's Rest tick, as the watch left it (FR-TRN-10).
    if (op.restOff case final off?) _session.setRestOff(off);
    final logged = _session.completeSet(
      setId: op.setId,
      at: op.at,
      heartRateAvg: op.heartRateAvg,
      heartRateMax: op.heartRateMax,
    );
    return logged == null ? WatchProblem.notReady : null;
  }

  /// A set already logged, changed on the watch: saved as the phone's own
  /// edit of a logged set (FR-TRN-08).
  WatchProblem? _fix(WatchOp op, _Target t) {
    if (t.row!.done != true) return WatchProblem.unknownSet;
    _session.goTo(_place(t));
    _figures(op);
    return _session.saveSet() ? null : WatchProblem.notReady;
  }

  /// A set still to do, changed ahead on the watch.
  WatchProblem? _save(WatchOp op, _Target t) {
    if (t.row!.done == true) return WatchProblem.loggedAlready;
    _session.goTo(_place(t));
    _figures(op);
    return null;
  }

  WatchProblem? _rest(WatchOp op, _Target t) {
    final setId = t.row?.id;
    if (setId == null || t.row!.done != true) return WatchProblem.unknownSet;
    _session.recordRest(setId, op.restSeconds);
    return null;
  }

  static WatchProblem? _skip(WatchOp op, _Target t) => null;

  WatchProblem? _effort(WatchOp op, _Target t) {
    final setId = t.row?.id;
    final rpe = op.rpe;
    if (setId == null || t.row!.done != true || rpe is! num) {
      return WatchProblem.unknownSet;
    }
    _session.recordEffort(setId, rpe.clamp(1, 10));
    return null;
  }

  WatchProblem? _addSet(WatchOp op, _Target t) {
    final sets = t.exercise.sets ?? const <SetView>[];
    if (op.again && sets.isNotEmpty) {
      _session.goTo((exercise: t.index, setNo: sets.last.setNo!));
      _session.repeatSet();
      return null;
    }
    _session.selectExercise(t.index);
    return _session.addSet() ? null : WatchProblem.tooMany;
  }

  /// Starts a session from the watch (FR-WATCH-02) with the watch's id for
  /// it, through the phone's own start: the next session or another of the
  /// block, a quick workout, or one of the person's types.
  Future<WatchAck> _start(String id, WatchOp op) async {
    final workoutId = op.workoutId;
    if (workoutId is! String || workoutId.isEmpty) {
      return WatchAck(id, WatchProblem.badOp);
    }
    final running = _state.workout;
    if (running != null && _state.view?['status'] != 'FINISHED') {
      return running.id == workoutId
          ? WatchAck(id)
          : WatchAck(id, WatchProblem.running);
    }
    final ref = op.ref;
    final quick = _ref.read(reminderStringsProvider).trainQuickWorkoutName;
    try {
      final started = await _startFrom(op, ref, workoutId, quick);
      if (!started) return WatchAck(id, WatchProblem.badOp);
    } on Object catch (error) {
      // Not started, say with no connection and nothing kept to start from:
      // the watch says to start on the phone.
      debugPrint('Watch start failed: ${error.runtimeType}');
      return WatchAck(id, WatchProblem.notReady);
    }
    _ref.invalidate(nextSessionProvider);
    return WatchAck(id);
  }

  /// Starts what [op] asks for as [workoutId]. False when it asks for
  /// nothing the phone can start.
  Future<bool> _startFrom(
    WatchOp op,
    String? ref,
    String workoutId,
    String quick,
  ) async {
    switch (op.from) {
      case 'next' || 'session' when ref != null:
        await _session.start(ref, weekNo: op.weekNo, withId: workoutId);
      case 'quick':
        await _session.startFree(quick, withId: workoutId);
      case 'type' when ref != null:
        final categories =
            _ref.read(sessionCategoriesProvider).value ?? const [];
        await _session.startFree(
          kindOf(categories, ref)?.type.name ?? quick,
          sessionTypeId: ref,
          withId: workoutId,
        );
      default:
        return false;
    }
    return true;
  }

  /// Once the session has ended from the watch, its notification and rest
  /// on the phone end with it, as when it ends on the phone.
  void _ended() {
    if (_state.view != null) return;
    _ref.read(sessionNoticeProvider).stop();
    _ref.read(restTimerProvider.notifier).dismiss();
  }

  /// The figures [op] gives the open set, each one the watch sent.
  void _figures(WatchOp op) {
    final s = _session;
    final f = op.figures;
    if (f.load case final load?) s.setLoad(load);
    if (f.reps case final reps?) s.setReps(reps);
    if (f.seconds case final seconds?) s.setSeconds(seconds);
    if (f.meters case final meters?) s.setMeters(meters);
    if (f.count case final count?) s.setCount(count);
    if (f.value case final value?) s.setValue(value);
    if (f.rest case final rest?) s.setRest(rest);
  }

  Map<String, Object?> _answered() {
    final raw = _ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.watchAnswered);
    if (raw == null) return const {};
    try {
      return (jsonDecode(raw) as Map).cast<String, Object?>();
    } on FormatException {
      return const {};
    }
  }

  void _keep(String id, Map<String, Object?> ack) {
    final all = {..._answered(), id: ack};
    final trimmed = all.length > kept
        ? Map.fromEntries(all.entries.skip(all.length - kept))
        : all;
    _ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.watchAnswered, jsonEncode(trimmed))
        .ignore();
  }
}
