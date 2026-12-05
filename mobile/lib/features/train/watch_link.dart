import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import 'effort.dart';
import 'live_session.dart';
import 'rest_buzz.dart';
import 'rest_timer.dart';
import 'session_notice_controller.dart';
import '../reminders/reminders.dart';
import 'block_grid_screen.dart';
import 'session_kinds_providers.dart';
import 'training_providers.dart';
import 'watch_settings.dart';
import '../update/app_update.dart';

/// The version of the watch protocol this phone speaks (SPEC §8.9). The
/// watch's copy is `Protocol.VERSION` in mobile/android/wear.
const watchProtocolVersion = 1;

/// Whether the phone's link to the watch is on (`watch.enabled`,
/// FR-WATCH-12): off until the watch app's slices are done. The phone keeps a
/// copy, so the link is right before the server answers.
final watchEnabledProvider = NotifierProvider<WatchEnabledController, bool>(
  WatchEnabledController.new,
);

class WatchEnabledController extends Notifier<bool> {
  static const key = 'watch.enabled';

  @override
  bool build() {
    try {
      return ref.read(deviceStoreProvider).getBool(DeviceKeys.watchEnabled) ??
          false;
    } on Object {
      return false;
    }
  }

  /// Fetches the setting from the server.
  Future<void> sync() async {
    final response = await ref.read(apiProvider).settings.getSettings();
    final value = response.settings
        ?.where((setting) => setting.key == key)
        .firstOrNull
        ?.value;
    final on = value is bool ? value : state;
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.watchEnabled, on);
    state = on;
  }
}

/// The session as the watch is sent it (SPEC §8.9): the phone's own view of
/// it, with the sets still to do as planned, in WorkoutView's field names, so
/// both sides read the same cases (mobile/test/fixtures/set_flow). Null
/// [state] or no session sends none, which the watch shows as nothing
/// running.
Map<String, Object?> watchSessionItem(
  LiveSessionState state, {
  required EffortScale effortScale,
  required RestBuzzSettings buzz,
  WatchSettings settings = const WatchSettings(),
  List<String> applied = const [],
  bool burns = true,
  Map<String, Object?>? start,
  String? update,
}) {
  final workout = state.workout;
  final running = workout != null && state.view?['status'] != 'FINISHED';
  final exercises = workout?.exercises ?? const <ExerciseView>[];
  final setNo = state.currentSetNo;
  return {
    'v': watchProtocolVersion,
    'session': running
        ? {
            'id': workout.id,
            'name': workout.name ?? '',
            'startedAt': workout.startedAt?.toUtc().toIso8601String(),
            'exercises': [for (final e in exercises) _exercise(e)],
            if (setNo != null && exercises.isNotEmpty)
              'at': {
                'exercise': state.exerciseIndex.clamp(0, exercises.length - 1),
                'setNo': setNo,
              },
            'effortScale': effortScale.name,
            // Only a session that burns energy is recorded as a workout on
            // the watch, for its heart rate and burn (FR-WATCH-08).
            'burns': burns,
          }
        : null,
    // Settings → Watch (FR-WATCH-11), and the phone's buzz for the watch.
    'settings': settings.toWatch(buzz),
    // What can be started from the watch while nothing runs (FR-WATCH-02).
    if (!running && start != null) 'start': start,
    // What the phone has done lately, so the watch stops sending it.
    'applied': applied,
    // `watch` or `phone`: which needs updating before the watch can start
    // anything (FR-UPD-06). A session already running carries on.
    'update': ?update,
  };
}

/// What the watch offers to start (FR-WATCH-02, FR-WATCH-10): the next
/// session in the block with its size and the volume to beat, any session of
/// the block (FR-TRN-07), a quick workout (FR-TRN-28), and the person's other
/// workout types (FR-TRN-46, [startsOnWatch]). [quickName] names a quick
/// workout, as on the phone.
Map<String, Object?> watchStartList({
  required NextSession? next,
  required BlockGrid? grid,
  required List<SessionCategoryView> categories,
  required String quickName,
}) => {
  if (next != null &&
      next.sessionTemplateId != null &&
      next.blockComplete != true)
    'next': {
      'ref': next.sessionTemplateId,
      'name': next.name ?? '',
      'weekNo': next.weekNo,
      'exercises': next.exercises,
      'sets': next.sets,
      'volumeToBeat': next.volumeToBeat,
    },
  'sessions': [
    for (final s in grid?.sessions ?? const <BlockGridSession>[])
      if (s.sessionTemplateId != null)
        {'ref': s.sessionTemplateId, 'name': s.name ?? ''},
  ],
  'types': [
    for (final c in categories)
      if (c.archived != true && _runsAProgramme(c))
        for (final t in c.types ?? const <SessionTypeView>[])
          if (t.archived != true && t.id != null && startsOnWatch(t))
            {'ref': t.id, 'name': t.name ?? ''},
  ],
  'quickName': quickName,
};

/// The quantities [type]'s sets record, in lower case as the server names
/// them.
Set<String> _records(SessionTypeView type) => {
  for (final r in type.setRecords ?? const <String>[]) r.toLowerCase(),
};

/// Whether [category] runs a programme: one of its types logs sets of weight
/// and reps, so its sessions are logged set by set, as the watch does.
bool _runsAProgramme(SessionCategoryView category) =>
    (category.types ?? const <SessionTypeView>[]).any((t) {
      final records = _records(t);
      return t.archived != true &&
          records.contains('weight') &&
          records.contains('reps');
    });

/// Whether [type], in a category that runs a programme, is offered on its own
/// in the watch's start list. Not one whose sets record weight: the next
/// session, Choose another and Quick workout start those. Not one whose sets
/// record a distance: a run or a ride is recorded by the watch's own GPS
/// workout and comes in from the person's devices (FR-DEV-06). Every rule is
/// on the type's own data, so a type the person adds follows it.
bool startsOnWatch(SessionTypeView type) {
  final records = _records(type);
  return !records.contains('weight') && !records.contains('distance');
}

Map<String, Object?> _exercise(ExerciseView e) => {
  'id': e.id,
  'exerciseId': e.exerciseId,
  'name': e.name ?? '',
  'weightUnit': e.weightUnit?.value,
  'weightStep': e.weightStep,
  'records': [for (final r in e.records ?? const []) r.value],
  'supersetWithNext': e.supersetWithNext ?? false,
  'restSeconds': e.restSeconds,
  'restAfter': e.restAfter ?? true,
  'targetSeconds': e.targetSeconds,
  'previousVolume': e.previousVolume,
  'volume': e.volume,
  'sets': [
    for (final s in e.sets ?? const <SetView>[])
      {
        'setNo': s.setNo,
        'id': s.id,
        'done': s.done ?? false,
        'kind': s.kind?.value,
        'restSeconds': s.restSeconds,
        'restOff': s.restOff ?? false,
        'enteredAmount': s.enteredAmount,
        'loadCounted': s.loadCounted,
        'reps': s.reps,
        'durationSeconds': s.durationSeconds,
        'distanceMeters': s.distanceMeters,
        'count': s.count,
        'value': s.value,
        'rpe': s.rpe,
        if (s.suggestion case final t?)
          'suggestion': {
            'amount': t.amount,
            'load': t.load,
            'reps': t.reps,
            'basis': t.basis,
          },
        if (s.last case final l?)
          'last': {
            'enteredAmount': l.enteredAmount,
            'loadCounted': l.loadCounted,
            'reps': l.reps,
            'durationSeconds': l.durationSeconds,
            'distanceMeters': l.distanceMeters,
            'count': l.count,
            'value': l.value,
            'kind': l.kind?.value,
          },
      },
  ],
};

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

  /// The answer to operation [op]: `{id, ok, problem?}`.
  Future<Map<String, Object?>> apply(Map<String, Object?> op) async {
    final id = op['id'];
    if (id is! String || id.isEmpty) return _ack('', problem: 'bad-op');
    final done = _answered();
    if (done[id] case final Map<String, Object?> before) return before;
    if (_inHand[id] case final running?) return running;
    final applying = _apply(id, op);
    _inHand[id] = applying;
    try {
      final ack = await applying;
      // A version this phone doesn't speak is asked again, once it updates.
      if (ack['problem'] != 'unsupported') _keep(id, ack);
      return ack;
    } on Object catch (error) {
      // The rule every queue shares (D80): with no connection or trouble
      // on the server the watch keeps it and sends it again (FR-WATCH-09).
      // Otherwise sending it again would go the same way, so the watch
      // hears why and lets it go.
      final answer = ApiProblem.from(error).queued;
      if (answer == QueuedAnswer.retry) rethrow;
      final ack = _ack(id, problem: answer.name);
      _keep(id, ack);
      return ack;
    } finally {
      _inHand.removeWhere((key, _) => key == id);
    }
  }

  Future<Map<String, Object?>> _apply(
    String id,
    Map<String, Object?> op,
  ) async {
    if (op['v'] case final int v when v > watchProtocolVersion) {
      return _ack(id, problem: 'unsupported');
    }
    if (op['op'] == 'start') {
      final ack = await _start(id, op);
      if (op['workoutId'] case final String started when ack['ok'] == true) {
        _ref.read(watchInUseProvider.notifier).using(started);
      }
      return ack;
    }
    final workout = _state.workout;
    if (workout == null) return _ack(id, problem: 'no-session');
    // The watch is being used for this session, so it buzzes, not the phone.
    if (workout.id case final String using) {
      _ref.read(watchInUseProvider.notifier).using(using);
    }
    if (op['op'] == 'finish') {
      if (op['workoutId'] != workout.id) return _ack(id, problem: 'no-session');
      try {
        await _session.finish(
          worn: (
            kcal: _int(op['kcal']),
            heartRateAvg: _int(op['heartRateAvg']),
            heartRateMax: _int(op['heartRateMax']),
          ),
        );
      } finally {
        _ended();
      }
      return _ack(id);
    }
    if (op['op'] == 'discard') {
      // Asked on the watch first, as on the phone: the session and its sets go.
      if (op['workoutId'] != workout.id) return _ack(id, problem: 'no-session');
      try {
        await _session.discard();
      } finally {
        _ended();
      }
      return _ack(id);
    }
    final exercises = workout.exercises ?? const <ExerciseView>[];
    final index = exercises.indexWhere((e) => e.id == op['entryId']);
    if (index < 0) return _ack(id, problem: 'unknown-set');
    final exercise = exercises[index];
    final setNo = op['setNo'] as int?;
    if (setNo == null && op['op'] != 'addSet') {
      return _ack(id, problem: 'unknown-set');
    }
    final row = setNo == null
        ? null
        : exercise.sets?.where((s) => s.setNo == setNo).firstOrNull;
    if (setNo != null && row == null) return _ack(id, problem: 'unknown-set');
    final place = (exercise: index, setNo: setNo ?? 0);
    switch (op['op']) {
      case 'goTo':
        _session.goTo(place);
        return _ack(id);
      case 'log':
        // Logged on the phone first: the first to reach it stands
        // (FR-WATCH-09), and the watch offers its own as another set.
        if (row!.done == true) {
          return row.id == op['setId']
              ? _ack(id)
              : _ack(id, problem: 'logged-already');
        }
        _session.goTo(place);
        _figures(op);
        _session.setKind(op['kind'] as String? ?? 'WORKING');
        _session.setRpe(op['rpe'] as num?);
        // The set's Rest tick, as the watch left it (FR-TRN-10).
        if (op['restOff'] case final bool off) _session.setRestOff(off);
        final logged = _session.completeSet(
          setId: op['setId'] as String?,
          at: DateTime.tryParse(op['at'] as String? ?? ''),
          heartRateAvg: _int(op['heartRateAvg']),
          heartRateMax: _int(op['heartRateMax']),
        );
        return logged == null ? _ack(id, problem: 'not-ready') : _ack(id);
      case 'fix':
        // A set already logged, changed on the watch: saved as the phone's
        // own edit of a logged set (FR-TRN-08).
        if (row!.done != true) return _ack(id, problem: 'unknown-set');
        _session.goTo(place);
        _figures(op);
        return _session.saveSet() ? _ack(id) : _ack(id, problem: 'not-ready');
      case 'save':
        if (row!.done == true) return _ack(id, problem: 'logged-already');
        _session.goTo(place);
        _figures(op);
        return _ack(id);
      case 'rest':
        final setId = row?.id;
        if (setId == null || row!.done != true) {
          return _ack(id, problem: 'unknown-set');
        }
        _session.recordRest(setId, op['restSeconds']! as int);
        return _ack(id);
      case 'skip':
        // Skipping ends the rest and changes nothing (FR-TRN-10).
        return _ack(id);
      case 'effort':
        final setId = row?.id;
        final rpe = op['rpe'];
        if (setId == null || row!.done != true || rpe is! num) {
          return _ack(id, problem: 'unknown-set');
        }
        _session.recordEffort(setId, rpe.clamp(1, 10));
        return _ack(id);
      case 'addSet':
        final sets = exercise.sets ?? const <SetView>[];
        if (op['again'] == true && sets.isNotEmpty) {
          _session.goTo((exercise: index, setNo: sets.last.setNo!));
          _session.repeatSet();
          return _ack(id);
        }
        _session.selectExercise(index);
        return _session.addSet() ? _ack(id) : _ack(id, problem: 'too-many');
      default:
        return _ack(id, problem: 'unsupported');
    }
  }

  /// Starts a session from the watch (FR-WATCH-02) with the watch's id for
  /// it, through the phone's own start: the next session or another of the
  /// block, a quick workout, or one of the person's types.
  Future<Map<String, Object?>> _start(
    String id,
    Map<String, Object?> op,
  ) async {
    final workoutId = op['workoutId'];
    if (workoutId is! String || workoutId.isEmpty) {
      return _ack(id, problem: 'bad-op');
    }
    final running = _state.workout;
    if (running != null && _state.view?['status'] != 'FINISHED') {
      return running.id == workoutId ? _ack(id) : _ack(id, problem: 'running');
    }
    final ref = op['ref'] as String?;
    final quick = _ref.read(reminderStringsProvider).trainQuickWorkoutName;
    try {
      switch (op['from']) {
        case 'next' || 'session' when ref != null:
          await _session.start(
            ref,
            weekNo: op['weekNo'] as int?,
            withId: workoutId,
          );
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
          return _ack(id, problem: 'bad-op');
      }
    } on Object catch (error) {
      // Not started, say with no connection and nothing kept to start from:
      // the watch says to start on the phone.
      debugPrint('Watch start failed: ${error.runtimeType}');
      return _ack(id, problem: 'not-ready');
    }
    _ref.invalidate(nextSessionProvider);
    return _ack(id);
  }

  /// Once the session has ended from the watch, its notification and rest
  /// on the phone end with it, as when it ends on the phone.
  void _ended() {
    if (_state.view != null) return;
    _ref.read(sessionNoticeProvider).stop();
    _ref.read(restTimerProvider.notifier).dismiss();
  }

  /// The figures [op] gives the open set, each one the watch sent.
  void _figures(Map<String, Object?> op) {
    final s = _session;
    if (op['enteredAmount'] ?? op['load'] case final num load) s.setLoad(load);
    if (op['reps'] case final int reps) s.setReps(reps);
    if (op['durationSeconds'] case final int seconds) s.setSeconds(seconds);
    if (op['distanceMeters'] ?? op['meters'] case final num m) s.setMeters(m);
    if (op['count'] case final int count) s.setCount(count);
    if (op['value'] case final num value) s.setValue(value);
    if (op['restSeconds'] case final int rest) s.setRest(rest);
  }

  /// A whole number the watch sent, if it sent one.
  static int? _int(Object? value) => value is num ? value.round() : null;

  static Map<String, Object?> _ack(String id, {String? problem}) => {
    'v': watchProtocolVersion,
    'id': id,
    'ok': problem == null,
    'problem': ?problem,
  };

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

/// The phone's side of the link (SPEC §8.9): a small Kotlin service
/// (`WatchLink.kt`) passes the watch's operations here over a platform
/// channel, and this sends the session back whenever the phone's view of it
/// changes. Only while `watch.enabled` is on.
final watchLinkProvider = Provider<WatchLink>((ref) {
  final link = WatchLink(ref);
  ref.onDispose(link.dispose);
  return link;
});

class WatchLink {
  WatchLink(this._ref) {
    _ref.listen(watchEnabledProvider, (_, on) => _switch(on));
    _switch(_ref.read(watchEnabledProvider));
  }

  static const channel = MethodChannel('app.relentless/watch');

  /// The session is sent at most this often: a tap changes it several times.
  static const settle = Duration(milliseconds: 300);

  final Ref _ref;
  late final WatchOps _ops = WatchOps(_ref);
  ProviderSubscription<LiveSessionState>? _session;
  List<ProviderSubscription<Object?>> _startSources = const [];
  Timer? _pending;
  String? _sent;
  bool _on = false;

  void _switch(bool on) {
    if (on == _on) return;
    _on = on;
    if (!on) {
      _session?.close();
      _session = null;
      for (final s in _startSources) {
        s.close();
      }
      _startSources = const [];
      _pending?.cancel();
      channel.setMethodCallHandler(null);
      return;
    }
    channel.setMethodCallHandler(_receive);
    _session = _ref.listen(
      liveSessionProvider,
      (_, _) => _schedule(),
      fireImmediately: true,
    );
    // What can be started from the watch, kept up to date (FR-WATCH-02).
    _startSources = [
      _ref.listen(nextSessionProvider, (_, _) => _schedule()),
      _ref.listen(blockGridProvider, (_, _) => _schedule()),
      _ref.listen(sessionCategoriesProvider, (_, _) => _schedule()),
      _ref.listen(watchSettingsProvider, (_, _) => _schedule()),
      _ref.listen(restBuzzProvider, (_, _) => _schedule()),
      _ref.listen(
        appUpdateProvider.select((u) => u.watchNotice),
        (_, _) => _schedule(),
      ),
    ];
  }

  Future<Object?> _receive(MethodCall call) async {
    if (call.method != 'op' || call.arguments is! String) return null;
    try {
      final op = (jsonDecode(call.arguments as String) as Map)
          .cast<String, Object?>();
      return jsonEncode(await _ops.apply(op));
    } on Object catch (error) {
      // The watch keeps the operation and sends it again (FR-WATCH-09).
      debugPrint('Watch operation not applied: ${error.runtimeType}');
      return null;
    }
  }

  void _schedule() {
    _pending?.cancel();
    _pending = Timer(settle, _send);
  }

  Future<void> _send() async {
    final item = jsonEncode(
      watchSessionItem(
        _ref.read(liveSessionProvider),
        effortScale: _ref.read(effortScaleProvider),
        buzz: _ref.read(restBuzzProvider),
        settings: _ref.read(watchSettingsProvider),
        applied: _ops.answered,
        burns: _burns(),
        start: watchStartList(
          next: _ref.read(nextSessionProvider).value,
          grid: _ref.read(blockGridProvider).value,
          categories: _ref.read(sessionCategoriesProvider).value ?? const [],
          quickName: _ref.read(reminderStringsProvider).trainQuickWorkoutName,
        ),
        update: _ref.read(appUpdateProvider).watchNotice,
      ),
    );
    if (item == _sent) return;
    try {
      await channel.invokeMethod<void>('session', item);
      _sent = item;
    } on MissingPluginException {
      // No watch support on this platform.
    } on PlatformException {
      // Sent again with the next change.
    }
  }

  /// Whether the running session's type burns energy (FR-TRN-41): a type
  /// not known yet counts as one that does, as on the server.
  bool _burns() {
    final typeId = _ref.read(liveSessionProvider).workout?.sessionTypeId;
    final categories = _ref.read(sessionCategoriesProvider).value ?? const [];
    return kindOf(categories, typeId)?.type.burnsEnergy != false;
  }

  void dispose() {
    _pending?.cancel();
    _session?.close();
    for (final s in _startSources) {
      s.close();
    }
    if (_on) channel.setMethodCallHandler(null);
  }
}
