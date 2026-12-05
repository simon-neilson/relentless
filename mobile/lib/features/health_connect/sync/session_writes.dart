import 'dart:convert';
import 'dart:io' show Platform;

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:health/health.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../../api/api_providers.dart';
import '../../../api/generated/relentless_api.dart';
import '../../../core/clock.dart';
import '../../../core/device_store.dart';
import '../../train/session_kinds_providers.dart';
import 'hc_records.dart';
import 'health_sync_source.dart';
import 'sync_types.dart';

/// Writing finished sessions to Health Connect (FR-DEV-13), so other apps see
/// them, without anything counting twice:
///
/// - Each is written with its own client record id, so writing it again
///   replaces it rather than adding a copy, and a session deleted here is
///   deleted there.
/// - Only the session goes, with its type, title and times: never calories,
///   steps or distance, so no total in Health Connect grows.
/// - A session another app already recorded (a watch's workout over the same
///   time) isn't written: Health Connect has it.
/// - What Relentless writes is never read back (FR-DEV-06): the sync skips
///   records whose origin is this app, on the phone and on the server.
/// - Only sessions whose type counts as exercise are written; a study or
///   practice session is not a workout.

/// The app's own package on Android and bundle id on iPhone: what Health
/// Connect and Apple Health give as the origin of what Relentless writes.
const ownHealthOrigin = 'app.relentless';

/// The client record id of a session written to Health Connect.
String sessionRecordId(String workoutId) => 'relentless-workout:$workoutId';

/// How far back sessions are written, and checked for changes or deletion.
const sessionWriteWindow = Duration(days: 30);

/// What Relentless writes to Health Connect. An interface, so tests use a fake.
abstract interface class SessionSink {
  Future<bool> canWrite();

  /// Shows Health Connect's permission screen for writing exercise sessions.
  Future<bool> requestWrite();

  /// Writes or replaces the session with [clientRecordId]; a higher
  /// [version] replaces an older one.
  Future<bool> write({
    required String clientRecordId,
    required double version,
    required HealthWorkoutActivityType type,
    required DateTime start,
    required DateTime end,
    String? title,
  });

  Future<bool> delete(String clientRecordId);
}

class PluginSessionSink implements SessionSink {
  PluginSessionSink(this._health);

  final Health _health;
  Future<Health>? _configured;

  Future<Health> get _ready =>
      _configured ??= _health.configure().then((_) => _health);

  @override
  Future<bool> canWrite() async =>
      await (await _ready).hasPermissions(
        const [HealthDataType.WORKOUT],
        permissions: const [HealthDataAccess.WRITE],
      ) ??
      false;

  @override
  Future<bool> requestWrite() async => (await _ready).requestAuthorization(
    const [HealthDataType.WORKOUT],
    permissions: const [HealthDataAccess.WRITE],
  );

  @override
  Future<bool> write({
    required String clientRecordId,
    required double version,
    required HealthWorkoutActivityType type,
    required DateTime start,
    required DateTime end,
    String? title,
  }) async => (await _ready).writeWorkoutData(
    activityType: type,
    start: start,
    end: end,
    title: title,
    // Logged in Relentless, not recorded by a sensor.
    recordingMethod: RecordingMethod.manual,
    clientRecordId: clientRecordId,
    clientRecordVersion: version,
  );

  @override
  Future<bool> delete(String clientRecordId) async =>
      (await _ready).deleteByClientRecordId(
        dataTypeKey: HealthDataType.WORKOUT,
        clientRecordId: clientRecordId,
      );
}

final sessionSinkProvider = Provider<SessionSink>(
  (ref) => PluginSessionSink(Health()),
);

/// Health workout types that only one platform has, from the plugin's list.
const _iosOnly = {
  'archery', 'curling', 'barre', 'bowling', 'climbing', 'cooldown', //
  'core_training', 'cross_training', 'disc_sports', 'equestrian_sports',
  'fishing', 'fitness_gaming', 'flexibility', 'functional_strength_training',
  'hand_cycling', 'hunting', 'lacrosse', 'mind_and_body', 'mixed_cardio',
  'pickleball', 'play', 'preparation_and_recovery', 'snow_sports',
  'social_dance', 'stairs', 'step_training', 'surfing', 'tai_chi',
  'track_and_field', 'traditional_strength_training', 'water_fitness',
  'water_sports', 'wheelchair_run_pace', 'wheelchair_walk_pace', 'wrestling',
  'underwater_diving',
};
const _androidOnly = {
  'biking_stationary', 'calisthenics', 'dancing', 'frisbee_disc', //
  'guided_breathing', 'ice_skating', 'paragliding', 'rock_climbing',
  'rowing_machine', 'running_treadmill', 'scuba_diving', 'skiing',
  'snowshoeing', 'stair_climbing_machine', 'strength_training',
  'swimming_open_water', 'swimming_pool', 'weightlifting', 'wheelchair',
};

/// The health workout type for a session type, from its own words: the first
/// of [aliases] that is a workout type this platform takes, else OTHER. The
/// words are the type's, held as data, so a new type maps itself.
HealthWorkoutActivityType workoutTypeFor(
  List<String> aliases, {
  required bool android,
}) {
  final byName = {
    for (final t in HealthWorkoutActivityType.values) t.name.toLowerCase(): t,
  };
  for (final alias in aliases) {
    final word = alias.toLowerCase().trim().replaceAll(RegExp('[ -]'), '_');
    final type = byName[word];
    if (type == null || type == HealthWorkoutActivityType.OTHER) continue;
    if (android ? _iosOnly.contains(word) : _androidOnly.contains(word)) {
      continue;
    }
    return type;
  }
  return HealthWorkoutActivityType.OTHER;
}

/// What one pass wrote, replaced and deleted.
typedef SessionWriteRun = ({int written, int deleted, int skipped});

/// Writes finished sessions to Health Connect, and takes back those deleted.
class SessionWrites {
  SessionWrites({
    required this.sink,
    required this.source,
    required this.store,
    required this.clock,
    required this.sessions,
    required this.categories,
    bool? android,
  }) : _android = android ?? (!kIsWeb && Platform.isAndroid);

  final SessionSink sink;
  final HealthSyncSource source;
  final SharedPreferencesWithCache store;
  final DateTime Function() clock;

  /// Finished sessions between two days, inclusive, as `yyyy-MM-dd`.
  final Future<List<WorkoutItem>> Function(String from, String to) sessions;
  final Future<List<SessionCategoryView>> Function() categories;
  final bool _android;

  /// Each written session's id and what was written, so a pass writes only
  /// what changed. No figures: a fingerprint of its type, title and times.
  Map<String, String> get _written {
    final text = store.getString(DeviceKeys.healthWrittenSessions);
    if (text == null) return {};
    try {
      return (jsonDecode(text) as Map).cast<String, String>();
    } on Object {
      return {};
    }
  }

  Future<void> _save(Map<String, String> written) =>
      store.setString(DeviceKeys.healthWrittenSessions, jsonEncode(written));

  Future<SessionWriteRun> run() async {
    if (!await sink.canWrite()) return (written: 0, deleted: 0, skipped: 0);
    final now = clock();
    final from = now.subtract(sessionWriteWindow);
    String day(DateTime d) => d.toIso8601String().substring(0, 10);
    final list = await sessions(day(from), day(now));
    final kinds = await categories();
    // Other apps' sessions over the window; Relentless's own are left out.
    final others = (await source.read(
      SyncType.exercise,
      from.subtract(const Duration(days: 1)),
      now,
    )).exercises;

    final written = _written;
    final kept = <String>{};
    var wrote = 0;
    var skipped = 0;
    for (final s in list) {
      if (_window(s) case (final id, final start, final end)) {
        final type = _typeOf(kinds, s.sessionTypeId);
        // A session whose type isn't exercise, or that another app recorded.
        if (type == null || _covered(others, start, end)) {
          skipped++;
          continue;
        }
        kept.add(id);
        if (await _write(s, id, type, start, end, written, now)) wrote++;
      }
    }

    // A session written before and no longer here, or no longer to write.
    var deleted = 0;
    for (final id in [...written.keys]) {
      if (kept.contains(id)) continue;
      if (await sink.delete(sessionRecordId(id))) {
        written.remove(id);
        deleted++;
      }
    }
    await _save(written);
    return (written: wrote, deleted: deleted, skipped: skipped);
  }

  /// A finished session's id, start and end; null for any other.
  static (String, DateTime, DateTime)? _window(WorkoutItem s) {
    final id = s.id;
    final start = s.startedAt;
    final end = s.endedAt;
    if (id == null ||
        start == null ||
        end == null ||
        !end.isAfter(start) ||
        s.status != WorkoutItemStatus.finished) {
      return null;
    }
    return (id, start, end);
  }

  static bool _covered(List<HcExercise> others, DateTime start, DateTime end) =>
      others.any((e) => e.start.isBefore(end) && e.end.isAfter(start));

  /// Writes a session unless it's unchanged since it was written; true when
  /// it was written now.
  Future<bool> _write(
    WorkoutItem s,
    String id,
    HealthWorkoutActivityType type,
    DateTime start,
    DateTime end,
    Map<String, String> written,
    DateTime now,
  ) async {
    final title = s.name;
    final fingerprint =
        '${type.name}|${title ?? ''}|${start.toUtc().toIso8601String()}|'
        '${end.toUtc().toIso8601String()}';
    if (written[id] == fingerprint) return false;
    final ok = await sink.write(
      clientRecordId: sessionRecordId(id),
      version: now.millisecondsSinceEpoch.toDouble(),
      type: type,
      start: start,
      end: end,
      title: title,
    );
    if (ok) written[id] = fingerprint;
    return ok;
  }

  /// The workout type for a session of [typeId], or null when its type
  /// doesn't count as exercise. A session with no type is weights, as Train
  /// has always shown it (FR-TRN-40).
  HealthWorkoutActivityType? _typeOf(
    List<SessionCategoryView> categories,
    String? typeId,
  ) {
    final SessionKind? kind = typeId == null
        ? _firstWeights(categories)
        : kindOf(categories, typeId);
    if (kind == null) return null;
    final exercise = kind.type.exercise ?? kind.category.exercise ?? false;
    if (!exercise) return null;
    return workoutTypeFor([
      kind.type.key ?? '',
      ...?kind.type.aliases,
    ], android: _android);
  }

  static SessionKind? _firstWeights(List<SessionCategoryView> categories) {
    for (final category in categories) {
      for (final type in category.types ?? const <SessionTypeView>[]) {
        if (type.archived != true &&
            (type.setRecords ?? const <String>[]).any(
              (r) => r.toUpperCase() == 'WEIGHT',
            )) {
          return (category: category, type: type);
        }
      }
    }
    return null;
  }
}

/// Whether this phone writes finished sessions to Health Connect: off until
/// turned on, since it asks for permission to write.
final sessionWritesOnProvider = NotifierProvider<SessionWritesOn, bool>(
  SessionWritesOn.new,
);

class SessionWritesOn extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.healthWriteSessions) ??
      false;

  /// Turns writing on, after Health Connect's permission screen, or off.
  /// False when permission wasn't given.
  Future<bool> set(bool on) async {
    if (on && !await ref.read(sessionSinkProvider).requestWrite()) {
      return false;
    }
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.healthWriteSessions, on);
    state = on;
    if (on) await write();
    return true;
  }

  /// Writes what changed, if writing is on. Never throws: the next sync
  /// tries again.
  Future<SessionWriteRun?> write() async {
    if (!state) return null;
    try {
      final api = ref.read(apiProvider);
      return await SessionWrites(
        sink: ref.read(sessionSinkProvider),
        source: ref.read(healthSyncSourceProvider),
        store: ref.read(deviceStoreProvider),
        clock: ref.read(clockProvider),
        sessions: (from, to) async =>
            (await api.training.getWorkouts(from: from, to: to)).workouts ??
            const [],
        categories: () async =>
            (await api.sessionCategories.getSessionCategories()).categories ??
            const [],
      ).run();
    } on Object {
      return null;
    }
  }
}
