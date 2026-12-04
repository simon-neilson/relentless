import 'dart:async';
import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import 'effort.dart';
import 'live_session.dart';
import 'rest_buzz.dart';
import 'session_kinds_providers.dart';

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
  List<String> applied = const [],
  bool burns = true,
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
    // INTEGRATION(watch): the watch's own settings from Settings → Watch
    // (FR-WATCH-11); until then the watch's defaults, and the phone's buzz.
    'settings': {'restPattern': (buzz.buzz ?? RestBuzz.twin).timings},
    // What the phone has done lately, so the watch stops sending it.
    'applied': applied,
  };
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

  /// The answer to operation [op]: `{id, ok, problem?}`.
  Future<Map<String, Object?>> apply(Map<String, Object?> op) async {
    final id = op['id'];
    if (id is! String || id.isEmpty) return _ack('', problem: 'bad-op');
    final done = _answered();
    if (done[id] case final Map<String, Object?> before) return before;
    final ack = await _apply(id, op);
    // A version this phone doesn't speak is asked again, once it updates.
    if (ack['problem'] != 'unsupported') _keep(id, ack);
    return ack;
  }

  Future<Map<String, Object?>> _apply(
    String id,
    Map<String, Object?> op,
  ) async {
    if (op['v'] case final int v when v > watchProtocolVersion) {
      return _ack(id, problem: 'unsupported');
    }
    if (op['op'] == 'start') {
      // INTEGRATION(watch): starting from the watch (FR-WATCH-02) comes with
      // its start list and tile.
      return _ack(id, problem: 'unsupported');
    }
    final workout = _state.workout;
    if (workout == null) return _ack(id, problem: 'no-session');
    if (op['op'] == 'finish') {
      if (op['workoutId'] != workout.id) return _ack(id, problem: 'no-session');
      await _session.finish(
        worn: (
          kcal: _int(op['kcal']),
          heartRateAvg: _int(op['heartRateAvg']),
          heartRateMax: _int(op['heartRateMax']),
        ),
      );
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
        final logged = _session.completeSet(
          setId: op['setId'] as String?,
          at: DateTime.tryParse(op['at'] as String? ?? ''),
          heartRateAvg: _int(op['heartRateAvg']),
          heartRateMax: _int(op['heartRateMax']),
        );
        return logged == null ? _ack(id, problem: 'not-ready') : _ack(id);
      case 'save':
        if (row!.done == true) return _ack(id, problem: 'logged-already');
        _session.goTo(place);
        _figures(op);
        return _ack(id);
      case 'rest' || 'skip':
        final setId = row?.id;
        if (setId == null || row!.done != true) {
          return _ack(id, problem: 'unknown-set');
        }
        _session.recordRest(
          setId,
          (op['restSeconds'] ?? op['takenSeconds'])! as int,
        );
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
  Timer? _pending;
  String? _sent;
  bool _on = false;

  void _switch(bool on) {
    if (on == _on) return;
    _on = on;
    if (!on) {
      _session?.close();
      _session = null;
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
        applied: _ops.answered,
        burns: _burns(),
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
    if (_on) channel.setMethodCallHandler(null);
  }
}
