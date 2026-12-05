import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../../core/device_store.dart';
import '../health_connect_gateway.dart';
import 'hc_records.dart';
import 'health_sync_source.dart';
import 'healthkit_channel.dart';
import 'session_writes.dart' show ownHealthOrigin;
import 'sync_types.dart';

/// Apple Health as the sync engine's source (FR-DEV-11, DESIGN IPHONE.md §3),
/// so `HealthSync` runs on iPhone unchanged. Swift only reads; the rules live
/// here, where the Linux tests reach them: sleep grouping, units, the combined
/// total as one more candidate, and what a change means for each kind.
class HealthKitSyncSource implements HealthSyncSource {
  HealthKitSyncSource(
    this._channel,
    this._sleepMemory, {
    DateTime Function()? clock,
  }) : _clock = clock ?? DateTime.now;

  final HealthKitChannel _channel;
  final SleepMemory _sleepMemory;
  final DateTime Function() _clock;

  /// The origin given to Apple Health's own total, with the overlap between
  /// apps removed: one more "app" in the larger-wins choice (FR-DEV-11).
  static const combinedOrigin = 'com.apple.Health';

  /// Sleep samples further apart than this are separate sessions.
  static const sleepGap = Duration(minutes: 30);

  /// How far around a period sleep is read, so a night that crosses its edge
  /// is grouped whole.
  static const sleepMargin = Duration(hours: 12);

  /// How long the ids of sessions already sent are kept, to know which to
  /// delete when a night is regrouped.
  static const sleepMemoryDays = 30;

  @override
  Future<HealthConnectAvailability> availability() async =>
      await _channel.available()
      ? HealthConnectAvailability.available
      : HealthConnectAvailability.notInstalled;

  @override
  Future<bool> requestRead(List<SyncType> types) => _channel.requestRead([
    for (final type in types) ...type.appleHealthTypes,
  ]);

  /// iOS never says whether reading was allowed, only whether it was asked
  /// (FR-IOS-03). A type that was refused reads as empty.
  @override
  Future<bool> canRead(SyncType type) async =>
      type.appleHealthTypes.isNotEmpty &&
      await _channel.asked(type.appleHealthTypes);

  // iOS has no separate permissions for history or the background.
  @override
  Future<bool> historyGranted() async => true;
  @override
  Future<bool> requestHistory() async => true;
  @override
  Future<bool> backgroundGranted() async => true;
  @override
  Future<bool> requestBackground() async => true;

  /// One anchor per HealthKit type behind [type], as JSON.
  @override
  Future<String> changesToken(SyncType type) async {
    if (type.appleHealthTypes.isEmpty) return '';
    return jsonEncode({
      for (final hkType in type.appleHealthTypes)
        hkType: await _channel.anchor(hkType),
    });
  }

  @override
  Future<HcChanges> changes(SyncType type, String token) async {
    final anchors = _anchors(type, token);
    if (anchors == null) {
      // Not a token this source made: read the type again (FR-DEV-04).
      return HcChanges(
        records: const HcRecords(),
        deletedIds: const [],
        nextToken: token,
        hasMore: false,
        expired: true,
      );
    }
    final added = <HkSample>[];
    final deleted = <String>[];
    var more = false;
    for (final MapEntry(key: hkType, value: anchor) in anchors.entries) {
      final page = await _channel.changes(hkType, anchor);
      added.addAll(page.added);
      deleted.addAll(page.deleted);
      more |= page.more;
      if (page.anchor case final next?) anchors[hkType] = next;
    }
    final next = jsonEncode(anchors);
    return switch (type.kind) {
      SyncKind.sleep => await _sleepChanges(added, deleted, next, more),
      _ when type == SyncType.basalMetabolicRate => HcChanges(
        records: HcRecords(readings: await _basalDays(added)),
        deletedIds: const [],
        nextToken: next,
        hasMore: more,
        expired: false,
      ),
      // Daily totals and heart rate are worked out again for the days their
      // samples touched; a deleted sample's day isn't known, so today and
      // yesterday, which every sync recounts, cover it.
      SyncKind.dailyTotal || SyncKind.heartRate => HcChanges(
        records: _records(type, added),
        deletedIds: const [],
        nextToken: next,
        hasMore: more,
        expired: false,
      ),
      SyncKind.measurement || SyncKind.exercise => HcChanges(
        records: _records(type, added),
        deletedIds: deleted,
        nextToken: next,
        hasMore: more,
        expired: false,
      ),
    };
  }

  Map<String, String>? _anchors(SyncType type, String token) {
    if (token.isEmpty) return null;
    try {
      final decoded = jsonDecode(token);
      if (decoded is! Map) return null;
      final anchors = {
        for (final hkType in type.appleHealthTypes)
          if (decoded[hkType] case final String anchor when anchor.isNotEmpty)
            hkType: anchor,
      };
      return anchors.length == type.appleHealthTypes.length ? anchors : null;
    } on FormatException {
      return null;
    }
  }

  @override
  Future<HcRecords> read(SyncType type, DateTime from, DateTime to) async {
    if (type.kind == SyncKind.sleep) {
      final samples = await _samples(
        type,
        from.subtract(sleepMargin),
        to.add(sleepMargin),
      );
      final sessions = [
        for (final session in groupSleep(samples))
          if (!session.start.isBefore(from) && session.start.isBefore(to))
            session,
      ];
      await _remember(sessions, const []);
      return HcRecords(sleep: sessions);
    }
    final samples = await _samples(type, from, to);
    if (type == SyncType.basalMetabolicRate) {
      return HcRecords(readings: await _basalDays(samples));
    }
    return _records(type, samples);
  }

  Future<List<HkSample>> _samples(
    SyncType type,
    DateTime from,
    DateTime to,
  ) async => [
    for (final hkType in type.appleHealthTypes)
      ...await _channel.samples(hkType, from, to),
  ];

  @override
  Future<List<HcTotal>> hourlyByApp(
    SyncType type,
    DateTime from,
    DateTime to,
  ) async {
    final samples = await _samples(type, from, to);
    final combined = <DateTime, double>{};
    for (final hkType in type.appleHealthTypes) {
      for (final total in await _channel.hourly(hkType, from, to)) {
        combined[total.start] = (combined[total.start] ?? 0) + total.value;
      }
    }
    return [
      ...hourlyTotals(samples),
      for (final MapEntry(key: hour, :value) in combined.entries)
        HcTotal(hour, value, origins: const [combinedOrigin]),
    ];
  }

  /// Each app's own hourly totals of [samples], shared out by time where a
  /// sample spans hours. What Relentless wrote is left out (FR-DEV-13).
  @visibleForTesting
  static List<HcTotal> hourlyTotals(Iterable<HkSample> samples) {
    final byAppHour = <(String, DateTime), double>{};
    for (final sample in samples) {
      if (_own(sample)) continue;
      final app = sample.source ?? '';
      final value = sample.value ?? 0;
      final start = sample.start;
      final end = sample.end.isAfter(start) ? sample.end : start;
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
    if (!to.isAfter(from) || type.appleHealthTypes.isEmpty) return null;
    double? sum;
    for (final hkType in type.appleHealthTypes) {
      final value = await _channel.total(hkType, from, to);
      if (value != null) sum = (sum ?? 0) + value;
    }
    return sum;
  }

  /// iOS doesn't let an app take back what it was given: the screen says to
  /// turn it off in the Health app instead (FR-IOS-03).
  @override
  Future<void> revoke() async {}

  // --- Mapping ---

  static bool _own(HkSample sample) => sample.source == ownHealthOrigin;

  HcRecords _records(SyncType type, List<HkSample> samples) {
    // What Relentless wrote is already here: never read it back (FR-DEV-13).
    final theirs = [
      for (final sample in samples)
        if (!_own(sample)) sample,
    ];
    return switch (type.kind) {
      SyncKind.dailyTotal => HcRecords(
        touched: [for (final sample in theirs) sample.start],
        readings: type == SyncType.floors
            ? [for (final sample in theirs) reading(type, sample)]
            : const [],
      ),
      SyncKind.measurement => HcRecords(
        readings: [for (final sample in theirs) reading(type, sample)],
      ),
      SyncKind.exercise => HcRecords(
        exercises: [for (final sample in theirs) _exercise(sample)],
      ),
      SyncKind.sleep => HcRecords(sleep: groupSleep(theirs)),
      SyncKind.heartRate => HcRecords(
        samples: [
          for (final sample in theirs) HcSample(sample.start, _bpm(sample)),
        ],
        touched: [for (final sample in theirs) sample.start],
      ),
    };
  }

  static HcExercise _exercise(HkSample sample) => HcExercise(
    id: sample.uuid,
    start: sample.start,
    end: sample.end,
    exerciseType: sample.activity ?? 'OTHER',
    distanceM: sample.distanceM,
    origin: sample.source,
    device: sample.device,
  );

  static int _bpm(HkSample sample) => (sample.value ?? 0).round();

  /// A reading in the registry's units: Apple Health keeps oxygen saturation
  /// and body fat as fractions, and glucose arrives in mg/dL.
  @visibleForTesting
  static HcReading reading(SyncType type, HkSample sample) {
    var value = sample.value ?? 0;
    if (type == SyncType.oxygenSaturation || type == SyncType.bodyFat) {
      if (value <= 1) value *= 100;
    }
    if (type == SyncType.bloodGlucose) value /= 18.0;
    return HcReading(
      id: sample.uuid,
      type: type.name,
      at: sample.start,
      value: value,
      value2: sample.value2,
      origin: sample.source,
      device: sample.device,
    );
  }

  /// Apple Health has no resting-burn reading, only resting energy in small
  /// samples through the day. Each whole day's total, as Apple Health adds it
  /// up, is that day's reading; today waits until it's over.
  Future<List<HcReading>> _basalDays(List<HkSample> samples) async {
    final now = _clock();
    final today = DateTime(now.year, now.month, now.day);
    final days = {
      for (final sample in samples)
        if (!_own(sample))
          DateTime(sample.start.year, sample.start.month, sample.start.day),
    }.where((day) => day.isBefore(today)).toList()..sort();
    final readings = <HcReading>[];
    for (final day in days) {
      final next = DateTime(day.year, day.month, day.day + 1);
      final kcal = await total(SyncType.basalMetabolicRate, day, next);
      if (kcal == null || kcal <= 0) continue;
      readings.add(
        HcReading(
          id: 'basal|${_dateKey(day)}',
          type: SyncType.basalMetabolicRate.name,
          at: day,
          value: kcal,
          origin: combinedOrigin,
        ),
      );
    }
    return readings;
  }

  static String _dateKey(DateTime day) =>
      '${day.year.toString().padLeft(4, '0')}-'
      '${day.month.toString().padLeft(2, '0')}-'
      '${day.day.toString().padLeft(2, '0')}';

  // --- Sleep ---

  /// Apple Health keeps sleep as separate samples, one per stage. Each app's
  /// samples with no gap over [sleepGap] are one session (IPHONE.md §3), whose
  /// id is the app and its start minute, so regrouping the same night gives
  /// the same id. Being in bed bounds a session but isn't a stage.
  @visibleForTesting
  static List<HcSleep> groupSleep(Iterable<HkSample> samples) {
    final byApp = <String, List<HkSample>>{};
    for (final sample in samples) {
      if (_own(sample)) continue;
      byApp.putIfAbsent(sample.source ?? '', () => []).add(sample);
    }
    final sessions = <HcSleep>[];
    for (final MapEntry(key: app, value: list) in byApp.entries) {
      list.sort((a, b) => a.start.compareTo(b.start));
      var group = <HkSample>[];
      DateTime? groupEnd;
      void close() {
        if (group.isEmpty) return;
        sessions.add(_session(app, group));
        group = [];
      }

      for (final sample in list) {
        if (groupEnd != null && sample.start.isAfter(groupEnd.add(sleepGap))) {
          close();
          groupEnd = null;
        }
        group.add(sample);
        if (groupEnd == null || sample.end.isAfter(groupEnd)) {
          groupEnd = sample.end;
        }
      }
      close();
    }
    sessions.sort((a, b) => a.start.compareTo(b.start));
    return sessions;
  }

  static HcSleep _session(String app, List<HkSample> samples) {
    final start = samples.first.start;
    final end = samples
        .map((s) => s.end)
        .reduce((a, b) => a.isAfter(b) ? a : b);
    final minute = start.toUtc().toIso8601String().substring(0, 16);
    return HcSleep(
      id: '$app|$minute',
      start: start,
      end: end,
      stages: [
        for (final sample in samples)
          if (_stage(sample.category) case final stage?)
            HcSleepStage(stage, sample.start, sample.end),
      ],
      origin: app.isEmpty ? null : app,
      device: samples.map((s) => s.device).nonNulls.firstOrNull,
    );
  }

  /// HealthKit's sleep values (HKCategoryValueSleepAnalysis) as the engine's
  /// stages; null for being in bed.
  static String? _stage(int? value) => switch (value) {
    0 => null,
    1 => 'sleeping',
    2 => 'awake',
    3 => 'light',
    4 => 'deep',
    5 => 'rem',
    _ => 'unknown',
  };

  /// A change to any sleep sample regroups its night. A deleted sample's night
  /// isn't known, so the last [sleepMemoryDays] are regrouped. Either way, a
  /// session sent before that's no longer there is deleted.
  Future<HcChanges> _sleepChanges(
    List<HkSample> added,
    List<String> deleted,
    String next,
    bool more,
  ) async {
    final theirs = [
      for (final sample in added)
        if (!_own(sample)) sample,
    ];
    if (theirs.isEmpty && deleted.isEmpty) {
      return HcChanges(
        records: const HcRecords(),
        deletedIds: const [],
        nextToken: next,
        hasMore: more,
        expired: false,
      );
    }
    final (from, to) = _regroupSpan(theirs, deleted);
    final around = groupSleep(
      await _samples(
        SyncType.sleep,
        from.subtract(sleepMargin),
        to.add(sleepMargin),
      ),
    );
    final sessions = [
      for (final session in around)
        if (session.end.isAfter(from) && session.start.isBefore(to)) session,
    ];
    final gone = _goneSleep(sessions, from, to);
    await _remember(sessions, gone);
    return HcChanges(
      records: HcRecords(sleep: sessions),
      deletedIds: gone,
      nextToken: next,
      hasMore: more,
      expired: false,
    );
  }

  /// The span of nights to regroup: the samples' own, or the last
  /// [sleepMemoryDays] when any were deleted.
  (DateTime, DateTime) _regroupSpan(
    List<HkSample> theirs,
    List<String> deleted,
  ) {
    if (deleted.isNotEmpty) {
      final to = _clock();
      return (to.subtract(const Duration(days: sleepMemoryDays)), to);
    }
    return (
      theirs.map((s) => s.start).reduce((a, b) => a.isBefore(b) ? a : b),
      theirs.map((s) => s.end).reduce((a, b) => a.isAfter(b) ? a : b),
    );
  }

  /// Sessions sent before, inside the span, that are no longer there.
  List<String> _goneSleep(List<HcSleep> sessions, DateTime from, DateTime to) {
    final ids = {for (final session in sessions) session.id};
    return [
      for (final known in _sleepMemory.load())
        if (!ids.contains(known.id) &&
            known.end.isAfter(from) &&
            known.start.isBefore(to))
          known.id,
    ];
  }

  Future<void> _remember(List<HcSleep> sessions, List<String> gone) async {
    final keepFrom = _clock().subtract(
      const Duration(days: sleepMemoryDays + 2),
    );
    final known = {
      for (final session in _sleepMemory.load())
        if (!gone.contains(session.id) && session.end.isAfter(keepFrom))
          session.id: session,
      for (final session in sessions)
        if (session.end.isAfter(keepFrom))
          session.id: KnownSleep(session.id, session.start, session.end),
    };
    await _sleepMemory.save(known.values.toList());
  }
}

/// A sleep session already sent, so a regrouped night can delete what's gone.
class KnownSleep {
  const KnownSleep(this.id, this.start, this.end);

  final String id;
  final DateTime start;
  final DateTime end;
}

/// Where the recent sleep sessions' ids are kept between syncs.
abstract interface class SleepMemory {
  List<KnownSleep> load();
  Future<void> save(List<KnownSleep> sessions);
}

/// [SleepMemory] in the device store, as JSON. Only ids and times: the ids
/// are an app's bundle ID and a start minute, nothing about the sleep itself.
class DeviceSleepMemory implements SleepMemory {
  const DeviceSleepMemory(this._store);

  final SharedPreferencesWithCache _store;

  @override
  List<KnownSleep> load() {
    final raw = _store.getString(DeviceKeys.healthKitSleep);
    if (raw == null) return const [];
    try {
      return [
        for (final item in jsonDecode(raw) as List<Object?>)
          if (item case {
            'id': final String id,
            'start': final int start,
            'end': final int end,
          })
            KnownSleep(
              id,
              DateTime.fromMillisecondsSinceEpoch(start),
              DateTime.fromMillisecondsSinceEpoch(end),
            ),
      ];
    } on FormatException {
      return const [];
    }
  }

  @override
  Future<void> save(List<KnownSleep> sessions) => _store.setString(
    DeviceKeys.healthKitSleep,
    jsonEncode([
      for (final session in sessions)
        {
          'id': session.id,
          'start': session.start.millisecondsSinceEpoch,
          'end': session.end.millisecondsSinceEpoch,
        },
    ]),
  );
}

/// [SleepMemory] held in memory, for tests and a background run that has no
/// store.
class InMemorySleepMemory implements SleepMemory {
  List<KnownSleep> sessions = [];

  @override
  List<KnownSleep> load() => List.of(sessions);

  @override
  Future<void> save(List<KnownSleep> sessions) async =>
      this.sessions = List.of(sessions);
}
