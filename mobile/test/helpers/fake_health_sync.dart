import 'dart:async';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/health_connect/sync/background_sync.dart';
import 'package:relentless/features/health_connect/sync/hc_records.dart';
import 'package:relentless/features/health_connect/sync/health_sync_source.dart';
import 'package:relentless/features/health_connect/sync/sync_backend.dart';
import 'package:relentless/features/health_connect/sync/sync_types.dart';

/// Health Connect for the sync engine, answered by the test: which types are
/// readable, the records each holds, Health Connect's hourly totals, and what
/// changed since each token.
class FakeHealthSyncSource implements HealthSyncSource {
  FakeHealthSyncSource({
    this.available = HealthConnectAvailability.available,
    Set<SyncType>? readable,
    this.history = true,
    this.background = true,
  }) : readable = readable ?? SyncType.values.toSet();

  HealthConnectAvailability available;
  final Set<SyncType> readable;
  bool history;
  bool background;
  bool revoked = false;
  List<SyncType>? asked;

  final readings = <HcReading>[];
  final exercises = <HcExercise>[];
  final sleep = <HcSleep>[];
  final samples = <HcSample>[];
  final hourly = <SyncType, List<HcTotal>>{};

  /// What [changes] answers for a token.
  final changesFor = <String, HcChanges>{};
  final failing = <SyncType>{};

  /// Types whose reads never answer, like a stuck Health Connect call.
  final hanging = <SyncType>{};

  /// Every read, as "type from to".
  final reads = <String>[];
  int _tokens = 0;

  @override
  Future<HealthConnectAvailability> availability() async => available;

  @override
  Future<bool> requestRead(List<SyncType> types) async {
    asked = types;
    return true;
  }

  @override
  Future<bool> canRead(SyncType type) async => readable.contains(type);

  @override
  Future<bool> historyGranted() async => history;

  /// Asking for history fails, as a closed or broken dialog can.
  bool historyFails = false;

  @override
  Future<bool> requestHistory() async {
    if (historyFails) throw StateError('history request failed');
    return history = true;
  }

  @override
  Future<bool> backgroundGranted() async => background;

  @override
  Future<bool> requestBackground() async => background = true;

  @override
  Future<String> changesToken(SyncType type) async =>
      '${type.name}-token-${++_tokens}';

  @override
  Future<HcChanges> changes(SyncType type, String token) async {
    if (failing.contains(type)) throw StateError('Rate limit exceeded');
    return changesFor[token] ??
        HcChanges(
          records: const HcRecords(),
          deletedIds: const [],
          nextToken: token,
          hasMore: false,
          expired: false,
        );
  }

  @override
  Future<HcRecords> read(SyncType type, DateTime from, DateTime to) async {
    if (hanging.contains(type)) return Completer<HcRecords>().future;
    if (failing.contains(type)) throw StateError('Rate limit exceeded');
    reads.add('${type.name} $from $to');
    bool inRange(DateTime at) => !at.isBefore(from) && at.isBefore(to);
    return switch (type.kind) {
      SyncKind.measurement => HcRecords(
        readings: [
          for (final r in readings)
            if (r.type == type.name && inRange(r.at)) r,
        ],
      ),
      SyncKind.exercise => HcRecords(
        exercises: [
          for (final e in exercises)
            if (inRange(e.start)) e,
        ],
      ),
      SyncKind.sleep => HcRecords(
        sleep: [
          for (final s in sleep)
            if (inRange(s.start)) s,
        ],
      ),
      SyncKind.heartRate => HcRecords(
        samples: [
          for (final s in samples)
            if (inRange(s.at)) s,
        ],
      ),
      SyncKind.dailyTotal => const HcRecords(),
    };
  }

  /// Health Connect's hourly totals, as one app, for [hourlyByApp].
  Future<List<HcTotal>> hourlyTotals(
    SyncType type,
    DateTime from,
    DateTime to,
  ) async => [
    if (hanging.contains(type)) ...await Completer<List<HcTotal>>().future,
    for (final t in hourly[type] ?? const <HcTotal>[])
      if (!t.start.isBefore(from) && t.start.isBefore(to)) t,
  ];

  /// Each app's own hourly totals, for [hourlyByApp]. Without any, it answers
  /// with [hourly], as one app.
  final byApp = <SyncType, List<HcTotal>>{};

  @override
  Future<List<HcTotal>> hourlyByApp(
    SyncType type,
    DateTime from,
    DateTime to,
  ) async {
    if (!byApp.containsKey(type)) return hourlyTotals(type, from, to);
    return [
      for (final t in byApp[type]!)
        if (!t.start.isBefore(from) && t.start.isBefore(to)) t,
    ];
  }

  @override
  Future<double?> total(SyncType type, DateTime from, DateTime to) async {
    final inside = [
      for (final t in hourly[type] ?? const <HcTotal>[])
        if (!t.start.isBefore(from) && t.start.isBefore(to)) t.value,
    ];
    return inside.isEmpty ? null : inside.reduce((a, b) => a + b);
  }

  @override
  Future<void> revoke() async => revoked = true;
}

/// The sync endpoints, answered by the test.
class FakeSyncBackend implements SyncBackend {
  FakeSyncBackend({List<TypeStatus>? types, this.historyDays = 365})
    : types = types ?? defaultTypes();

  List<TypeStatus> types;
  int historyDays;
  int retentionDays = 30;
  List<String> syncedMeasurementTypes = const [];
  bool statusFails = false;
  final sent = <SyncBatchRequest>[];
  Object? failWith;

  /// Sending never answers, like a request stuck on a bad connection.
  bool hangs = false;

  /// The registry's default types, all on except those the spec has off, with
  /// no changes tokens yet.
  static List<TypeStatus> defaultTypes({Map<String, String>? tokens}) => [
    for (final type in SyncType.values)
      TypeStatus(
        aggregation: TypeStatusAggregation.sum,
        claudeSees: false,
        count: 0,
        countLast7Days: 0,
        defaultState: TypeStatusDefaultState.enabled,
        health: TypeStatusHealth.off,
        ignored: false,
        record: '',
        sources: const [],
        storedAs: TypeStatusStoredAs.dailyActivity,
        key: type.name,
        enabled: !const {
          SyncType.respiratoryRate,
          SyncType.bodyTemperature,
          SyncType.vo2Max,
          SyncType.bloodGlucose,
          SyncType.hydration,
        }.contains(type),
        importable: true,
        changeToken: tokens?[type.name],
        lastSyncedAt: tokens?[type.name] == null
            ? null
            : DateTime.utc(2026, 11, 28, 20),
      ),
    const TypeStatus(
      aggregation: TypeStatusAggregation.sum,
      claudeSees: false,
      count: 0,
      countLast7Days: 0,
      defaultState: TypeStatusDefaultState.enabled,
      health: TypeStatusHealth.off,
      ignored: false,
      record: '',
      sources: [],
      storedAs: TypeStatusStoredAs.dailyActivity,
      key: 'nutrition',
      enabled: false,
      importable: false,
    ),
  ];

  @override
  Future<SyncStatus> status() async {
    if (statusFails) throw StateError('offline');
    return SyncStatus(
      hub: SyncHub.healthConnect,
      registryVersion: 0,
      types: types,
      historyDays: historyDays,
      hrRawRetentionDays: retentionDays,
      backgroundIntervalMinutes: 60,
      syncedMeasurementTypes: syncedMeasurementTypes,
    );
  }

  @override
  Future<SyncBatchResponse> send(SyncBatchRequest batch) async {
    if (failWith != null) throw failWith!;
    if (hangs) return Completer<SyncBatchResponse>().future;
    sent.add(batch);
    return SyncBatchResponse(
      created:
          (batch.measurements?.length ?? 0) +
          (batch.sleep?.length ?? 0) +
          (batch.exercises?.length ?? 0),
      updated: 0,
      unchanged: 0,
      deleted: batch.deletions?.length ?? 0,
      merged: 0,
      attached: 0,
      skipped: 0,
    );
  }

  /// Everything sent, across requests.
  List<T> all<T>(List<T>? Function(SyncBatchRequest) list) => [
    for (final batch in sent) ...?list(batch),
  ];
}

/// Background sync, recorded instead of handed to WorkManager.
class FakeSyncScheduler implements BackgroundSyncScheduler {
  Duration? scheduled;
  bool cancelled = false;

  @override
  Future<void> schedule(Duration every) async {
    scheduled = every;
    cancelled = false;
  }

  @override
  Future<void> cancel() async {
    scheduled = null;
    cancelled = true;
  }
}
