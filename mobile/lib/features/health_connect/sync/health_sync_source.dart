import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:health/health.dart';

import '../../../core/device_store.dart';
import '../device_hub.dart';
import '../health_connect_gateway.dart';
import 'hc_records.dart';
import 'healthkit_channel.dart';
import 'healthkit_source.dart';
import 'session_writes.dart' show ownHealthOrigin;
import 'sync_types.dart';

/// What the sync engine reads from Health Connect (SPEC §8.2). An interface,
/// so tests run the engine against a fake Health Connect.
abstract interface class HealthSyncSource {
  Future<HealthConnectAvailability> availability();

  /// Shows Health Connect's permission screen for [types] only (FR-DEV-01).
  Future<bool> requestRead(List<SyncType> types);

  Future<bool> canRead(SyncType type);

  /// Records from before the 30 days ahead of granting access (FR-DEV-03).
  Future<bool> historyGranted();
  Future<bool> requestHistory();

  /// Reading while the app isn't open, for background sync.
  Future<bool> backgroundGranted();
  Future<bool> requestBackground();

  /// A token to read [type]'s changes from now on.
  Future<String> changesToken(SyncType type);

  /// What changed since [token]. Call again with [HcChanges.nextToken] while
  /// [HcChanges.hasMore].
  Future<HcChanges> changes(SyncType type, String token);

  /// Every record of [type] that started between [from] and [to].
  Future<HcRecords> read(SyncType type, DateTime from, DateTime to);

  /// Each app's own hourly totals of [type], from the raw records: one total
  /// per app per hour, with that app as its only origin. For daily totals,
  /// where the app with the largest total wins rather than Health Connect's
  /// app priority (FR-DEV-06). A record that spans hours is shared out by time.
  Future<List<HcTotal>> hourlyByApp(SyncType type, DateTime from, DateTime to);

  /// Health Connect's total of a daily-total type over one period, such as an
  /// exercise session; null if there's no data.
  Future<double?> total(SyncType type, DateTime from, DateTime to);

  /// Takes back every permission the app was given (FR-DEV-08).
  Future<void> revoke();
}

/// Health Connect through the `health` plugin.
class PluginHealthSyncSource implements HealthSyncSource {
  PluginHealthSyncSource(this._health, this._gateway);

  final Health _health;
  final HealthConnectGateway _gateway;
  Future<Health>? _configured;

  Future<Health> get _ready =>
      _configured ??= _health.configure().then((_) => _health);

  @override
  Future<HealthConnectAvailability> availability() => _gateway.availability();

  @override
  Future<bool> requestRead(List<SyncType> types) async {
    final healthTypes = [for (final type in types) ...type.healthTypes];
    return (await _ready).requestAuthorization(
      healthTypes,
      permissions: [for (final _ in healthTypes) HealthDataAccess.READ],
    );
  }

  @override
  Future<bool> canRead(SyncType type) async =>
      // A type only Apple Health has is never readable here.
      type.inHealthConnect && await _gateway.canRead(type.primary);

  @override
  Future<bool> historyGranted() => _gateway.historyGranted();

  @override
  Future<bool> requestHistory() => _gateway.requestHistory();

  @override
  Future<bool> backgroundGranted() async =>
      (await _ready).isHealthDataInBackgroundAuthorized();

  @override
  Future<bool> requestBackground() async {
    final health = await _ready;
    if (!await health.isHealthDataInBackgroundAvailable()) return false;
    return health.requestHealthDataInBackgroundAuthorization();
  }

  @override
  Future<String> changesToken(SyncType type) async => !type.inHealthConnect
      ? ''
      : await (await _ready).getChangesToken(types: type.healthTypes) ?? '';

  @override
  Future<HcChanges> changes(SyncType type, String token) async {
    final response = await (await _ready).getChanges(changesToken: token);
    if (response == null) {
      return HcChanges(
        records: const HcRecords(),
        deletedIds: const [],
        nextToken: token,
        hasMore: false,
        expired: true,
      );
    }
    return HcChanges(
      records: _records(type, response.upsertedDataPoints),
      deletedIds: response.deletedRecordIds,
      nextToken: response.nextChangesToken,
      hasMore: response.hasMore,
      expired: response.changesTokenExpired,
    );
  }

  @override
  Future<HcRecords> read(SyncType type, DateTime from, DateTime to) async {
    final health = await _ready;
    final points = <HealthDataPoint>[];
    for (final healthType in type.healthTypes) {
      await for (final page in health.getHealthDataPages(
        types: [healthType],
        startTime: from,
        endTime: to,
      )) {
        points.addAll(page.points);
        if (page.isLastPageForType) break;
      }
    }
    return _records(type, points);
  }

  @override
  Future<List<HcTotal>> hourlyByApp(
    SyncType type,
    DateTime from,
    DateTime to,
  ) async {
    final health = await _ready;
    final points = <HealthDataPoint>[];
    for (final healthType in type.healthTypes) {
      await for (final page in health.getHealthDataPages(
        types: [healthType],
        startTime: from,
        endTime: to,
      )) {
        points.addAll(page.points);
        if (page.isLastPageForType) break;
      }
    }
    return hourlyTotals(points);
  }

  /// Each app's own hourly totals of [points]: one total per app per hour,
  /// with that app as its only origin. A record that spans hours is shared out
  /// by time. A record that comes twice (the same id) counts once.
  @visibleForTesting
  static List<HcTotal> hourlyTotals(Iterable<HealthDataPoint> points) {
    final seen = <String>{};
    final byAppHour = <(String, DateTime), double>{};
    for (final point in points) {
      if (point.uuid.isNotEmpty && !seen.add(point.uuid)) continue;
      if (isOwn(point)) continue;
      final app = appOf(point) ?? '';
      final value = _number(point);
      final start = point.dateFrom;
      final end = point.dateTo.isAfter(start) ? point.dateTo : start;
      final length = end.difference(start).inMilliseconds;
      var hour = DateTime(start.year, start.month, start.day, start.hour);
      while (true) {
        final next = hour.add(const Duration(hours: 1));
        final overlap = length == 0
            ? 1.0
            : ((end.isBefore(next) ? end : next)
                          .difference(start.isAfter(hour) ? start : hour)
                          .inMilliseconds /
                      length)
                  .clamp(0.0, 1.0);
        byAppHour[(app, hour)] =
            (byAppHour[(app, hour)] ?? 0) + value * overlap;
        if (!end.isAfter(next)) break;
        hour = next;
      }
    }
    return [
      for (final MapEntry(key: (app, hour), :value) in byAppHour.entries)
        HcTotal(hour, value, origins: app.isEmpty ? const [] : [app]),
    ];
  }

  @override
  Future<double?> total(SyncType type, DateTime from, DateTime to) async {
    final seconds = to.difference(from).inSeconds;
    if (seconds <= 0 || !type.inHealthConnect) return null;
    final points = await (await _ready).getHealthIntervalDataFromTypes(
      startDate: from,
      endDate: to,
      types: [type.primary],
      interval: seconds,
    );
    if (points.isEmpty) return null;
    return points.fold<double>(0, (sum, point) => sum + _number(point));
  }

  @override
  Future<void> revoke() async => (await _ready).revokePermissions();

  // --- Mapping the plugin's points ---

  HcRecords _records(SyncType type, List<HealthDataPoint> points) {
    // What Relentless wrote is already here: never read it back (FR-DEV-13).
    final mine = [
      for (final point in points)
        if (type.healthTypes.contains(point.type) && !isOwn(point)) point,
    ];
    return switch (type.kind) {
      SyncKind.dailyTotal => HcRecords(
        touched: [for (final point in mine) point.dateFrom],
        readings: type == SyncType.floors
            ? [for (final point in mine) _reading(type, point)]
            : const [],
      ),
      SyncKind.measurement => HcRecords(readings: _readings(type, mine)),
      SyncKind.exercise => HcRecords(
        exercises: [for (final point in mine) _exercise(point)],
      ),
      SyncKind.sleep => HcRecords(sleep: _sleep(mine)),
      SyncKind.heartRate => HcRecords(
        samples: [
          for (final point in mine)
            HcSample(point.dateFrom, _number(point).round()),
        ],
        touched: [for (final point in mine) point.dateFrom],
      ),
    };
  }

  List<HcReading> _readings(SyncType type, List<HealthDataPoint> points) {
    if (type != SyncType.bloodPressure) {
      return [for (final point in points) _reading(type, point)];
    }
    // Systolic and diastolic come as two points of one record.
    final byId = <String, List<HealthDataPoint>>{};
    for (final point in points) {
      byId.putIfAbsent(point.uuid, () => []).add(point);
    }
    return [
      for (final pair in byId.values)
        if (pair.any((p) => p.type == HealthDataType.BLOOD_PRESSURE_SYSTOLIC))
          HcReading(
            id: pair.first.uuid,
            type: type.name,
            at: pair.first.dateFrom,
            value: _number(
              pair.firstWhere(
                (p) => p.type == HealthDataType.BLOOD_PRESSURE_SYSTOLIC,
              ),
            ),
            value2: pair
                .where((p) => p.type == HealthDataType.BLOOD_PRESSURE_DIASTOLIC)
                .map(_number)
                .firstOrNull,
            origin: _origin(pair.first),
            device: pair.first.deviceModel,
          ),
    ];
  }

  HcReading _reading(SyncType type, HealthDataPoint point) {
    var value = _number(point);
    // The registry's units: oxygen saturation as a percentage, glucose in
    // mmol/L.
    if (type == SyncType.oxygenSaturation && value <= 1) value *= 100;
    if (type == SyncType.bloodGlucose) value /= 18.0;
    return HcReading(
      id: point.uuid,
      type: type.name,
      at: point.dateFrom,
      value: value,
      origin: _origin(point),
      device: point.deviceModel,
    );
  }

  HcExercise _exercise(HealthDataPoint point) {
    final value = point.value;
    final workout = value is WorkoutHealthValue ? value : null;
    return HcExercise(
      id: point.uuid,
      start: point.dateFrom,
      end: point.dateTo,
      exerciseType: workout?.workoutActivityType.name ?? 'OTHER',
      distanceM: workout?.totalDistance?.toDouble(),
      origin: _origin(point),
      device: point.deviceModel,
    );
  }

  /// Sessions, with their stages: the plugin gives each stage as a point with
  /// its session's id.
  List<HcSleep> _sleep(List<HealthDataPoint> points) {
    final sessions = <String, HealthDataPoint>{};
    final stages = <String, List<HcSleepStage>>{};
    for (final point in points) {
      if (point.type == HealthDataType.SLEEP_SESSION) {
        sessions[point.uuid] = point;
      } else {
        stages
            .putIfAbsent(point.uuid, () => [])
            .add(
              HcSleepStage(_stage(point.type), point.dateFrom, point.dateTo),
            );
      }
    }
    return [
      for (final session in sessions.values)
        HcSleep(
          id: session.uuid,
          start: session.dateFrom,
          end: session.dateTo,
          stages: stages[session.uuid] ?? const [],
          origin: _origin(session),
          device: session.deviceModel,
        ),
    ];
  }

  static String _stage(HealthDataType type) => switch (type) {
    HealthDataType.SLEEP_AWAKE => 'awake',
    HealthDataType.SLEEP_AWAKE_IN_BED => 'awakeInBed',
    HealthDataType.SLEEP_LIGHT => 'light',
    HealthDataType.SLEEP_DEEP => 'deep',
    HealthDataType.SLEEP_REM => 'rem',
    HealthDataType.SLEEP_ASLEEP => 'sleeping',
    HealthDataType.SLEEP_OUT_OF_BED => 'outOfBed',
    _ => 'unknown',
  };

  static double _number(HealthDataPoint point) {
    final value = point.value;
    return value is NumericHealthValue ? value.numericValue.toDouble() : 0;
  }

  /// The app that wrote [point]: its package on Android, its bundle id on
  /// iOS. The plugin leaves `sourceId` empty on Android and gives the package
  /// as `sourceName`, so reading `sourceId` alone made every app look the same
  /// and their steps were added up (FR-DEV-06).
  @visibleForTesting
  static String? appOf(HealthDataPoint point) {
    if (point.sourceId.isNotEmpty) return point.sourceId;
    if (point.sourceName.isNotEmpty) return point.sourceName;
    return null;
  }

  /// Whether Relentless wrote [point] itself (FR-DEV-13).
  @visibleForTesting
  static bool isOwn(HealthDataPoint point) => appOf(point) == ownHealthOrigin;

  static String? _origin(HealthDataPoint point) => appOf(point);
}

/// The source for this phone's hub: Apple Health on iPhone, Health Connect
/// everywhere else.
final healthSyncSourceProvider = Provider<HealthSyncSource>(
  (ref) => ref.watch(deviceHubProvider) == DeviceHub.appleHealth
      ? HealthKitSyncSource(
          ref.watch(healthKitChannelProvider),
          DeviceSleepMemory(ref.watch(deviceStoreProvider)),
        )
      : PluginHealthSyncSource(
          Health(),
          ref.watch(healthConnectGatewayProvider),
        ),
);
