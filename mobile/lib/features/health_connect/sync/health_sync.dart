import 'dart:async';
import 'dart:convert';
import 'dart:math' as math;

import 'package:dio/dio.dart';

import '../../../api/generated/relentless_api.dart';
import '../health_connect_gateway.dart';
import 'hc_records.dart';
import 'health_sync_source.dart';
import 'sync_backend.dart';
import 'sync_types.dart';

/// How a sync run ended.
enum SyncOutcome { done, unavailable, failed }

/// What one sync run did, for the status screen.
class SyncRun {
  const SyncRun({
    required this.at,
    required this.outcome,
    this.sent = 0,
    this.created = 0,
    this.updated = 0,
    this.deleted = 0,
    this.failedTypes = const [],
    this.typeErrors = const {},
    this.readTypes = const [],
    this.failedAt,
    this.reason,
    this.todayOnly = false,
    this.timings = const [],
  });

  final DateTime at;
  final SyncOutcome outcome;

  /// Records, days and samples sent.
  final int sent;
  final int created;
  final int updated;
  final int deleted;

  /// Types whose read failed, by registry key.
  final List<String> failedTypes;

  /// Why each failed type's read failed, by registry key: `not_permitted`,
  /// `timed_out`, `rate_limited` or `read_failed`.
  final Map<String, String> typeErrors;

  /// Types read and sent, by registry key. A type in neither list is switched
  /// off.
  final List<String> readTypes;

  /// Where a failed run stopped, and why: `timed_out`, `rate_limited`,
  /// `not_permitted`, `server` or `failed`.
  final SyncStep? failedAt;
  final String? reason;

  /// A quick refresh of today's totals ([HealthSync.refreshToday]), not a
  /// full sync.
  final bool todayOnly;

  /// How long each Health Connect read and server request took, in order. For
  /// working out what's slow; it holds no health values.
  final List<SyncTiming> timings;

  /// From the first call's start to the last call's end.
  Duration get took =>
      timings.fold(Duration.zero, (total, t) => total + t.took);

  SyncRun withTimings(List<SyncTiming> timings) => SyncRun(
    at: at,
    outcome: outcome,
    sent: sent,
    created: created,
    updated: updated,
    deleted: deleted,
    failedTypes: failedTypes,
    typeErrors: typeErrors,
    readTypes: readTypes,
    failedAt: failedAt,
    reason: reason,
    todayOnly: todayOnly,
    timings: timings,
  );
}

/// One Health Connect read or server request in a sync run: what it was (a
/// type's registry key, `sync status` or `sending`), how long it took, and
/// whether it timed out or failed.
class SyncTiming {
  const SyncTiming(this.what, this.took, {this.outcome = 'ok'});

  final String what;
  final Duration took;

  /// `ok`, `timed_out` or `failed`.
  final String outcome;
}

/// The steps of a sync run, in order.
enum SyncStep {
  /// Asking the server what to read.
  starting,

  /// Reading each type's records or changes from Health Connect.
  reading,

  /// Reading heart rate, a day at a time.
  heartRate,

  /// Adding up daily totals (steps, calories), a month at a time.
  dailyTotals,

  /// Sending to the server.
  sending,
}

/// How far a sync run has got, for the status screen: the step, the type being
/// read, if any, and how many parts of the step are done out of [total].
class SyncProgress {
  const SyncProgress(this.step, {this.type, this.done = 0, this.total = 0});

  final SyncStep step;
  final SyncType? type;
  final int done;
  final int total;

  /// Done out of total, or null when the step has no count.
  double? get fraction => total > 0 ? done / total : null;
}

/// A Health Connect or server call that took longer than [HealthSync.stepTimeout].
class SyncTimeout implements Exception {
  const SyncTimeout(this.what);

  final String what;

  @override
  String toString() => 'SyncTimeout: $what took too long';
}

class _StepFailed implements Exception {
  const _StepFailed(this.step, this.error);

  final SyncStep step;
  final Object error;
}

/// Reads Health Connect and sends what's new to the backend (FR-DEV-03,
/// FR-DEV-04, SPEC §8.2).
///
/// - **First sync of a type** (no changes token on the server): a changes token
///   is taken first, so nothing that arrives meanwhile is missed, then the
///   history is read back to `sync.historyDays` (or 30 days, without Health
///   Connect's history permission).
/// - **After that**, only what changed since the token, deletions included.
///   An expired token reads the type again from its last sync.
/// - **Daily totals** (steps, calories, distance, floors) are each app's own
///   hourly totals, and each day the app with the largest total wins (apps are
///   never added up), for every day a change touched plus today and yesterday.
/// - **Heart rate** is summarised per day on the phone; raw samples are sent
///   only for `sync.hrRawRetentionDays`.
/// - Each record's version is a hash of what's sent, so the server skips
///   records that haven't changed.
///
/// Changes tokens go with the last request of a run, so a run that fails part
/// way is simply read again next time, and the server's dedupe makes that
/// harmless.
class HealthSync {
  HealthSync({
    required this.source,
    required this.backend,
    DateTime Function()? clock,
    this.batchSize = 100,
    this.stepTimeout = const Duration(seconds: 90),
    this.sendTimeout = const Duration(minutes: 3),
    this.onProgress,
    this.rereadDailyTotals = false,
  }) : _clock = clock ?? DateTime.now;

  /// Raised when the daily totals already sent were worked out wrongly, so
  /// each phone reads its whole history of them once more ([rereadDailyTotals]).
  /// 2: apps' steps were added up, since every app looked the same (1 Dec
  /// 2026).
  static const dailyTotalsVersion = 2;

  /// Reads the daily totals' whole history in this run, whatever their changes
  /// tokens say, so every day already sent is worked out again. Only [run]
  /// does; [refreshToday] reads today only.
  final bool rereadDailyTotals;

  final HealthSyncSource source;
  final SyncBackend backend;
  final DateTime Function() _clock;

  /// The most items (records, days, deletions) in one request. The server
  /// checks each against what it has, so this stays small enough for a request
  /// to finish well inside [sendTimeout].
  final int batchSize;

  /// The most heart rate samples in one request. The server stores them in
  /// bulk, so many more fit; 30 days of a watch's samples run to tens of
  /// thousands.
  static const samplesBatchSize = 5000;

  /// The longest any one Health Connect read or server request may take. A
  /// call that takes longer stops the run (or that type's read) as timed out,
  /// rather than leaving it spinning.
  final Duration stepTimeout;

  /// The longest one upload may take: longer than [stepTimeout], since the
  /// server checks every record in it.
  final Duration sendTimeout;

  /// Told as the run moves through its steps.
  final void Function(SyncProgress progress)? onProgress;

  /// Daily totals are read from Health Connect this many days at a time.
  static const totalsWindowDays = 31;

  void _progress(
    SyncStep step, {
    SyncType? type,
    int done = 0,
    int total = 0,
  }) => onProgress?.call(
    SyncProgress(step, type: type, done: done, total: total),
  );

  /// [call], unless it takes longer than [stepTimeout].
  Future<T> _timed<T>(Future<T> call, String what, {Duration? limit}) async {
    final watch = Stopwatch()..start();
    try {
      final result = await call.timeout(
        limit ?? stepTimeout,
        onTimeout: () => throw SyncTimeout(what),
      );
      _timings.add(SyncTiming(what, watch.elapsed));
      return result;
    } catch (error) {
      _timings.add(
        SyncTiming(
          what,
          watch.elapsed,
          outcome: error is SyncTimeout ? 'timed_out' : 'failed',
        ),
      );
      rethrow;
    }
  }

  final _timings = <SyncTiming>[];

  /// Runs one step, so a failure says where it happened.
  Future<T> _step<T>(SyncStep step, Future<T> Function() body) async {
    try {
      return await body();
    } on _StepFailed {
      rethrow;
    } catch (error) {
      throw _StepFailed(step, error);
    }
  }

  /// Heart rate is read a day at a time, so its history goes back only this
  /// far on the first sync.
  static const heartRateHistoryDays = 30;

  /// How far back a read without the history permission can go (FR-DEV-03).
  static const withoutHistoryDays = 30;

  Future<SyncRun> run() => _guard(false, _run);

  /// Today's daily totals only (steps, calories, distance, floors), for a
  /// quick refresh: a handful of calls instead of a full sync's history. It
  /// sends no changes tokens, so the next full sync still reads everything new.
  Future<SyncRun> refreshToday() => _guard(true, _today);

  Future<SyncRun> _guard(
    bool todayOnly,
    Future<SyncRun> Function(DateTime now) body,
  ) async {
    final now = _clock();
    _timings.clear();
    _progress(SyncStep.starting);
    try {
      return (await body(now)).withTimings(List.of(_timings));
    } on _StepFailed catch (failure) {
      return SyncRun(
        at: now,
        outcome: SyncOutcome.failed,
        failedAt: failure.step,
        reason: _reason(failure.error),
        todayOnly: todayOnly,
        timings: List.of(_timings),
      );
    }
  }

  Future<SyncRun> _today(DateTime now) async {
    final available = await _step(
      SyncStep.starting,
      () => _timed(source.availability(), 'Health Connect'),
    );
    if (available != HealthConnectAvailability.available) {
      return SyncRun(
        at: now,
        outcome: SyncOutcome.unavailable,
        todayOnly: true,
      );
    }
    final status = await _step(
      SyncStep.starting,
      () => _timed(backend.status(), 'sync status'),
    );
    final types = <SyncType>{};
    final failed = <String>[];
    final typeErrors = <String, String>{};
    for (final typeStatus in status.types ?? const <TypeStatus>[]) {
      final type = SyncType.forKey(typeStatus.key ?? '');
      if (type == null ||
          type.kind != SyncKind.dailyTotal ||
          typeStatus.enabled != true ||
          typeStatus.importable != true) {
        continue;
      }
      try {
        if (await _timed(source.canRead(type), type.name)) {
          types.add(type);
        } else {
          failed.add(type.name);
          typeErrors[type.name] = 'not_permitted';
        }
      } catch (error) {
        failed.add(type.name);
        typeErrors[type.name] = _code(error);
      }
    }
    if (types.isEmpty) {
      return SyncRun(
        at: now,
        outcome: SyncOutcome.done,
        failedTypes: failed,
        typeErrors: typeErrors,
        todayOnly: true,
      );
    }
    final days = await _step(
      SyncStep.dailyTotals,
      () => _dayTotals(types, [_day(now)], now),
    );
    var created = 0;
    var updated = 0;
    if (days.isNotEmpty) {
      _progress(SyncStep.sending, done: 0, total: 1);
      final response = await _step(
        SyncStep.sending,
        () => _timed(
          backend.send(SyncBatchRequest(days: days)),
          'sending',
          limit: sendTimeout,
        ),
      );
      created = (response.created ?? 0).toInt();
      updated = (response.updated ?? 0).toInt();
    }
    return SyncRun(
      at: now,
      outcome: SyncOutcome.done,
      sent: days.length,
      created: created,
      updated: updated,
      failedTypes: failed,
      typeErrors: typeErrors,
      readTypes: [for (final type in types) type.name],
      todayOnly: true,
    );
  }

  Future<SyncRun> _run(DateTime now) async {
    final available = await _step(
      SyncStep.starting,
      () => _timed(source.availability(), 'Health Connect'),
    );
    if (available != HealthConnectAvailability.available) {
      return SyncRun(at: now, outcome: SyncOutcome.unavailable);
    }
    final status = await _step(
      SyncStep.starting,
      () => _timed(backend.status(), 'sync status'),
    );
    final today = _day(now);
    var historyDays = status.historyDays ?? 365;
    if (!await source.historyGranted()) {
      historyDays = math.min(historyDays, withoutHistoryDays);
    }
    final historyFrom = today.subtract(Duration(days: historyDays));
    final retentionDays = status.hrRawRetentionDays ?? 30;

    final reports = <TypeReport>[];
    final failed = <String>[];
    final typeErrors = <String, String>{};
    final read = <String>[];
    final collected = _Collected();
    final readable = <SyncType, TypeStatus>{};

    final wanted = [
      for (final typeStatus in status.types ?? const <TypeStatus>[])
        if (SyncType.forKey(typeStatus.key ?? '') != null &&
            typeStatus.enabled == true &&
            typeStatus.importable == true)
          (SyncType.forKey(typeStatus.key!)!, typeStatus),
    ];
    for (final (index, (type, typeStatus)) in wanted.indexed) {
      _progress(
        SyncStep.reading,
        type: type,
        done: index,
        total: wanted.length,
      );
      final bool permitted;
      try {
        permitted = await _timed(source.canRead(type), type.name);
      } catch (error) {
        reports.add(TypeReport(recordType: type.name, error: _code(error)));
        failed.add(type.name);
        typeErrors[type.name] = _code(error);
        continue;
      }
      if (!permitted) {
        reports.add(TypeReport(recordType: type.name, error: 'not_permitted'));
        failed.add(type.name);
        typeErrors[type.name] = 'not_permitted';
        continue;
      }
      readable[type] = typeStatus;
      try {
        final token = typeStatus.changeToken;
        final String next;
        if (token == null ||
            token.isEmpty ||
            (rereadDailyTotals && type.kind == SyncKind.dailyTotal)) {
          next = await _readHistory(type, historyFrom, now, collected);
        } else {
          next = await _readChanges(
            type,
            token,
            typeStatus,
            historyFrom,
            now,
            collected,
          );
        }
        reports.add(TypeReport(recordType: type.name, changeToken: next));
        read.add(type.name);
      } catch (error) {
        reports.add(TypeReport(recordType: type.name, error: _code(error)));
        failed.add(type.name);
        typeErrors[type.name] = _code(error);
      }
    }

    final request = await _build(
      collected,
      readable.keys.toSet(),
      now,
      today,
      retentionDays,
    );
    final result = await _step(SyncStep.sending, () => _send(request, reports));
    return SyncRun(
      at: now,
      outcome: SyncOutcome.done,
      sent: result.sent,
      created: result.created,
      updated: result.updated,
      deleted: result.deleted,
      failedTypes: failed,
      typeErrors: typeErrors,
      readTypes: read,
    );
  }

  // --- Reading ---

  Future<String> _readHistory(
    SyncType type,
    DateTime from,
    DateTime now,
    _Collected into,
  ) async {
    // The token first: whatever arrives while the history is read comes in as
    // a change next time.
    final token = await _timed(source.changesToken(type), type.name);
    var start = from;
    if (type.kind == SyncKind.heartRate) {
      final limit = _day(now)
          .subtract(const Duration(days: heartRateHistoryDays - 1));
      if (start.isBefore(limit)) start = limit;
      for (var day = start; !day.isAfter(now); day = _next(day)) {
        into.heartRateDays.add(day);
      }
      return token;
    }
    if (type.kind == SyncKind.dailyTotal) {
      for (var day = start; !day.isAfter(now); day = _next(day)) {
        into.days.add(day);
      }
      return token;
    }
    // Records, a month at a time.
    while (start.isBefore(now)) {
      final end = start.add(const Duration(days: 30));
      into.add(
        await _timed(
          source.read(type, start, end.isAfter(now) ? now : end),
          type.name,
        ),
      );
      start = end;
    }
    return token;
  }

  Future<String> _readChanges(
    SyncType type,
    String token,
    TypeStatus typeStatus,
    DateTime historyFrom,
    DateTime now,
    _Collected into,
  ) async {
    var current = token;
    while (true) {
      final changes = await _timed(source.changes(type, current), type.name);
      if (changes.expired) {
        final since = typeStatus.lastSyncedAt?.toLocal().subtract(
          const Duration(days: 1),
        );
        final from = since == null || since.isBefore(historyFrom)
            ? historyFrom
            : _day(since);
        return _readHistory(type, from, now, into);
      }
      into.add(changes.records);
      into.deletedIds.addAll(changes.deletedIds);
      for (final at in changes.records.touched) {
        (type.kind == SyncKind.heartRate ? into.heartRateDays : into.days).add(
          _day(at.toLocal()),
        );
      }
      current = changes.nextToken;
      if (!changes.hasMore) return current;
    }
  }

  // --- Building the batch ---

  Future<_Request> _build(
    _Collected collected,
    Set<SyncType> readable,
    DateTime now,
    DateTime today,
    int retentionDays,
  ) async {
    final request = _Request();

    // The same thing from more than one app: the larger wins (FR-DEV-06).
    _replace(collected.readings, largerReadingsWin(collected.readings));
    _replace(
      collected.exercises,
      longerSessionsWin(
        collected.exercises,
        (e) => e.start,
        (e) => e.end,
        (e) => e.origin,
      ),
    );
    _replace(
      collected.sleep,
      longerSessionsWin(
        collected.sleep,
        (s) => s.start,
        (s) => s.end,
        (s) => s.origin,
      ),
    );

    for (final (index, reading) in collected.readings.indexed) {
      if (index % 200 == 199) await _breathe();
      if (reading.type == SyncType.floors.name) continue;
      request.measurements.add(
        _versioned(
          (version) => MeasurementRecord(
            recordType: reading.type,
            externalId: reading.id,
            version: version,
            at: reading.at.toUtc(),
            value: reading.value,
            value2: reading.value2,
            dataOrigin: reading.origin,
            device: reading.device,
          ),
        ),
      );
    }

    // Heart rate: whole days, summarised, plus raw samples kept for a while.
    final samplesByDay = <DateTime, List<HcSample>>{};
    if (readable.contains(SyncType.heartRate)) {
      final hrDays = collected.heartRateDays.toList()..sort();
      for (final (index, day) in hrDays.indexed) {
        _progress(
          SyncStep.heartRate,
          type: SyncType.heartRate,
          done: index,
          total: hrDays.length,
        );
        var samples = (await _step(
          SyncStep.heartRate,
          () => _timed(
            source.read(SyncType.heartRate, day, _next(day)),
            'heart rate',
          ),
        )).samples;
        samplesByDay[day] = samples;
        // Samples at the same moment from more than one app: the larger wins.
        final atOnce = <DateTime, HcSample>{};
        for (final sample in samples) {
          final other = atOnce[sample.at];
          if (other == null || sample.bpm > other.bpm) {
            atOnce[sample.at] = sample;
          }
        }
        if (atOnce.length != samples.length) {
          samples = atOnce.values.toList()
            ..sort((a, b) => a.at.compareTo(b.at));
          samplesByDay[day] = samples;
        }
        if (samples.isEmpty) continue;
        request.heartRateDays.add(_heartRateDay(day, samples));
        final keepFrom = now.subtract(Duration(days: retentionDays));
        for (final sample in samples) {
          if (retentionDays > 0 && !sample.at.isBefore(keepFrom)) {
            request.heartRateSamples.add(
              HeartRateSample(at: sample.at.toUtc(), bpm: sample.bpm),
            );
          }
        }
      }
    }

    for (final exercise in collected.exercises) {
      request.exercises.add(
        await _step(
          SyncStep.reading,
          () => _exercise(exercise, readable, samplesByDay),
        ),
      );
    }

    for (final sleep in collected.sleep) {
      request.sleep.add(
        _versioned(
          (version) => SleepRecord(
            externalId: sleep.id,
            version: version,
            startAt: sleep.start.toUtc(),
            endAt: sleep.end.toUtc(),
            stages: [
              for (final stage in sleep.stages)
                SleepStage(
                  stage: stage.stage,
                  startAt: stage.start.toUtc(),
                  endAt: stage.end.toUtc(),
                ),
            ],
            dataOrigin: sleep.origin,
            device: sleep.device,
          ),
        ),
      );
    }

    // Daily totals: every day touched, and always today and yesterday, which
    // are still filling in.
    final dailyTypes = readable
        .where((type) => type.kind == SyncKind.dailyTotal)
        .toSet();
    if (dailyTypes.isNotEmpty) {
      final days = {
        ...collected.days,
        today,
        today.subtract(const Duration(days: 1)),
      }.toList()..sort();
      request.days.addAll(
        await _step(
          SyncStep.dailyTotals,
          () => _dayTotals(dailyTypes, days, now),
        ),
      );
    }

    request.deletions.addAll([
      for (final id in collected.deletedIds) Deletion(externalId: id),
    ]);
    return request;
  }

  Future<List<DeviceDayTotals>> _dayTotals(
    Set<SyncType> types,
    List<DateTime> days,
    DateTime now,
  ) async {
    // A month at a time: a whole year of hourly totals in one call is slow
    // enough on a phone to look stuck.
    final windows = <(DateTime, DateTime)>[];
    for (var start = days.first; start.isBefore(now);) {
      final end = DateTime(
        start.year,
        start.month,
        start.day + totalsWindowDays,
      );
      windows.add((start, end.isAfter(now) ? now : end));
      start = end;
    }
    final hourly = <SyncType, List<HcTotal>>{
      for (final type in types) type: [],
    };
    final steps = types.length * windows.length;
    var done = 0;
    for (final type in types) {
      for (final (from, to) in windows) {
        _progress(SyncStep.dailyTotals, type: type, done: done++, total: steps);
        hourly[type]!.addAll(
          await _timed(source.hourlyByApp(type, from, to), type.name),
        );
      }
    }
    for (final type in types) {
      hourly[type] = _largestWins(hourly[type]!);
    }
    // Each type's hours grouped by day once: looking through a year of hours
    // for every day froze the app (Android's "not responding").
    final byDay = <SyncType, Map<DateTime, List<HcTotal>>>{
      for (final MapEntry(key: type, value: totals) in hourly.entries)
        type: _groupByDay(totals),
    };
    final result = <DeviceDayTotals>[];
    for (final (index, day) in days.indexed) {
      if (index % 50 == 49) await _breathe();
      double? sum(SyncType type) {
        final totals = byDay[type]?[day];
        if (totals == null || totals.isEmpty) return null;
        return totals.fold<double>(0, (s, t) => s + t.value);
      }

      final origins = <String>{
        for (final days in byDay.values)
          for (final total in days[day] ?? const <HcTotal>[]) ...total.origins,
      };
      final steps = sum(SyncType.steps);
      List<int>? byHour;
      if (steps != null) {
        byHour = List.filled(24, 0);
        for (final total in byDay[SyncType.steps]![day]!) {
          byHour[total.start.toLocal().hour] += total.value.round();
        }
      }
      final totals = DeviceDayTotals(
        date: _date(day),
        asOf: (now.isBefore(_next(day)) ? now : _next(day)).toUtc(),
        steps: steps?.round(),
        stepsByHour: byHour,
        totalKcal: _round(sum(SyncType.totalCalories)),
        activeKcal: _round(sum(SyncType.activeCalories)),
        distanceM: _round(sum(SyncType.distance)),
        floors: _round(sum(SyncType.floors)),
        dataOrigins: origins.isEmpty ? null : (origins.toList()..sort()),
      );
      if (totals.steps != null ||
          totals.totalKcal != null ||
          totals.activeKcal != null ||
          totals.distanceM != null ||
          totals.floors != null) {
        result.add(totals);
      }
    }
    return result;
  }

  /// How close two readings of one type from different apps must be to count
  /// as the same reading (FR-DEV-06).
  static const sameReadingWithin = Duration(minutes: 30);

  static void _replace<T>(List<T> list, List<T> kept) {
    if (kept.length == list.length) return;
    list
      ..clear()
      ..addAll(kept);
  }

  /// Readings of one type from different apps within [sameReadingWithin] of
  /// each other are the same reading, and the larger value wins, whatever the
  /// app (FR-DEV-06). Readings from the same app are all kept.
  static List<HcReading> largerReadingsWin(List<HcReading> readings) {
    final byType = <String, List<HcReading>>{};
    for (final reading in readings) {
      byType.putIfAbsent(reading.type, () => []).add(reading);
    }
    final kept = <HcReading>[];
    for (final list in byType.values) {
      list.sort((a, b) => a.at.compareTo(b.at));
      final out = <HcReading>[];
      for (final reading in list) {
        final rival = out.lastIndexWhere(
          (k) =>
              k.origin != reading.origin &&
              reading.at.difference(k.at).abs() <= sameReadingWithin,
        );
        if (rival < 0) {
          out.add(reading);
        } else if (reading.value > out[rival].value) {
          out[rival] = reading;
        }
      }
      kept.addAll(out);
    }
    return kept;
  }

  /// Sessions (workouts, sleep) from different apps that overlap are the same
  /// session, and the longer wins, whatever the app (FR-DEV-06).
  static List<T> longerSessionsWin<T>(
    List<T> sessions,
    DateTime Function(T) start,
    DateTime Function(T) end,
    String? Function(T) origin,
  ) {
    final sorted = List.of(sessions)
      ..sort((a, b) => start(a).compareTo(start(b)));
    final out = <T>[];
    Duration length(T s) => end(s).difference(start(s));
    for (final session in sorted) {
      final rival = out.lastIndexWhere(
        (k) =>
            origin(k) != origin(session) &&
            start(session).isBefore(end(k)) &&
            start(k).isBefore(end(session)),
      );
      if (rival < 0) {
        out.add(session);
      } else if (length(session) > length(out[rival])) {
        out[rival] = session;
      }
    }
    return out;
  }

  /// A daily total from more than one app (a watch and the phone, say) isn't
  /// added up, and Health Connect's app priority isn't used: each day, the app
  /// with the largest total wins, and its hours are the day's (FR-DEV-06).
  static Map<DateTime, List<HcTotal>> _groupByDay(List<HcTotal> totals) {
    final byDay = <DateTime, List<HcTotal>>{};
    for (final total in totals) {
      byDay.putIfAbsent(_day(total.start.toLocal()), () => []).add(total);
    }
    return byDay;
  }

  /// Lets the app draw a frame in the middle of long work, so the screen
  /// stays responsive.
  static Future<void> _breathe() => Future<void>.delayed(Duration.zero);

  static List<HcTotal> _largestWins(List<HcTotal> byApp) {
    final byDay = <DateTime, Map<String, List<HcTotal>>>{};
    for (final total in byApp) {
      final app = total.origins.firstOrNull ?? '';
      byDay
          .putIfAbsent(_day(total.start.toLocal()), () => {})
          .putIfAbsent(app, () => [])
          .add(total);
    }
    double sum(List<HcTotal> totals) =>
        totals.fold<double>(0, (s, t) => s + t.value);
    return [
      for (final apps in byDay.values)
        ...apps.values.reduce((a, b) => sum(b) > sum(a) ? b : a),
    ];
  }

  Future<ExerciseRecord> _exercise(
    HcExercise exercise,
    Set<SyncType> readable,
    Map<DateTime, List<HcSample>> samplesByDay,
  ) async {
    Future<double?> total(SyncType type) async => readable.contains(type)
        ? _round(await source.total(type, exercise.start, exercise.end))
        : null;
    final totalKcal = await total(SyncType.totalCalories);
    final activeKcal = await total(SyncType.activeCalories);
    List<HcSample> samples = const [];
    if (readable.contains(SyncType.heartRate)) {
      final known = samplesByDay[_day(exercise.start.toLocal())];
      samples = known != null
          ? [
              for (final s in known)
                if (!s.at.isBefore(exercise.start) &&
                    s.at.isBefore(exercise.end))
                  s,
            ]
          : (await source.read(
              SyncType.heartRate,
              exercise.start,
              exercise.end,
            )).samples;
    }
    final bpm = [for (final s in samples) s.bpm];
    return _versioned(
      (version) => ExerciseRecord(
        externalId: exercise.id,
        version: version,
        startAt: exercise.start.toUtc(),
        endAt: exercise.end.toUtc(),
        exerciseType: exercise.exerciseType,
        title: exercise.title,
        totalKcal: totalKcal,
        activeKcal: activeKcal,
        distanceM: exercise.distanceM,
        minHeartRate: bpm.isEmpty ? null : bpm.reduce(math.min),
        avgHeartRate: bpm.isEmpty
            ? null
            : _round(bpm.reduce((a, b) => a + b) / bpm.length),
        maxHeartRate: bpm.isEmpty ? null : bpm.reduce(math.max),
        dataOrigin: exercise.origin,
        device: exercise.device,
      ),
    );
  }

  HeartRateDay _heartRateDay(DateTime day, List<HcSample> samples) {
    final bpm = [for (final s in samples) s.bpm];
    final last = samples
        .map((s) => s.at)
        .reduce((a, b) => a.isAfter(b) ? a : b);
    return HeartRateDay(
      date: _date(day),
      minBpm: bpm.reduce(math.min),
      avgBpm: _round(bpm.reduce((a, b) => a + b) / bpm.length),
      maxBpm: bpm.reduce(math.max),
      samples: bpm.length,
      lastSampleAt: last.toUtc(),
    );
  }

  // --- Sending ---

  Future<_Sent> _send(_Request request, List<TypeReport> reports) async {
    final chunks = request.chunks(batchSize, samplesBatchSize);
    final sent = _Sent();
    for (final (index, chunk) in chunks.indexed) {
      final last = index == chunks.length - 1;
      _progress(SyncStep.sending, done: index, total: chunks.length);
      final response = await _timed(
        backend.send(
          SyncBatchRequest(
            days: chunk.days,
            exercises: chunk.exercises,
            measurements: chunk.measurements,
            sleep: chunk.sleep,
            heartRateDays: chunk.heartRateDays,
            heartRateSamples: chunk.heartRateSamples,
            deletions: chunk.deletions,
            types: last ? reports : const [],
          ),
        ),
        'sending',
        limit: sendTimeout,
      );
      sent.sent += chunk.size;
      sent.created += (response.created ?? 0).toInt();
      sent.updated += (response.updated ?? 0).toInt();
      sent.deleted += (response.deleted ?? 0).toInt();
    }
    return sent;
  }

  // --- Helpers ---

  /// Builds a record, then again with its version: a hash of everything else
  /// in it, so the server skips a record that hasn't changed.
  static T _versioned<T>(T Function(String version) build) {
    final draft = build('') as dynamic;
    final fields = Map<String, Object?>.of(
      draft.toJson() as Map<String, Object?>,
    )..remove('version');
    return build(_hash(jsonEncode(fields)));
  }

  /// 64-bit FNV-1a, as hex. Not for security: only to notice a change.
  ///
  /// Native 64-bit ints wrap on overflow, which is the modulo FNV needs, so
  /// this gives the same hashes as the earlier BigInt version (which was slow
  /// enough, over a year of records, to freeze the app). Android only: on the
  /// web, ints are doubles.
  static String _hash(String text) {
    var hash = 0xcbf29ce484222325;
    for (final unit in utf8.encode(text)) {
      hash = (hash ^ unit) * 0x100000001b3;
    }
    return BigInt.from(hash).toUnsigned(64).toRadixString(16).padLeft(16, '0');
  }

  /// Why a step failed, for the status screen.
  static String _reason(Object error) {
    if (error is SyncTimeout) return 'timed_out';
    if (error is DioException) {
      return switch (error.type) {
        DioExceptionType.connectionTimeout ||
        DioExceptionType.sendTimeout ||
        DioExceptionType.receiveTimeout => 'timed_out',
        DioExceptionType.connectionError => 'offline',
        DioExceptionType.badResponse => 'server',
        _ => 'failed',
      };
    }
    final code = _code(error);
    return code == 'read_failed' ? 'failed' : code;
  }

  static String _code(Object error) {
    if (error is SyncTimeout) return 'timed_out';
    final text = error.toString().toLowerCase();
    if (text.contains('rate') || text.contains('quota')) return 'rate_limited';
    if (text.contains('permission') || text.contains('security')) {
      return 'not_permitted';
    }
    return 'read_failed';
  }

  static DateTime _day(DateTime at) => DateTime(at.year, at.month, at.day);

  static DateTime _next(DateTime day) =>
      DateTime(day.year, day.month, day.day + 1);

  static String _date(DateTime day) =>
      '${day.year.toString().padLeft(4, '0')}-'
      '${day.month.toString().padLeft(2, '0')}-'
      '${day.day.toString().padLeft(2, '0')}';

  static double? _round(double? value) =>
      value == null ? null : (value * 10).round() / 10;
}

class _Collected {
  final readings = <HcReading>[];
  final exercises = <HcExercise>[];
  final sleep = <HcSleep>[];
  final deletedIds = <String>[];
  final days = <DateTime>{};
  final heartRateDays = <DateTime>{};

  void add(HcRecords records) {
    readings.addAll(records.readings);
    exercises.addAll(records.exercises);
    sleep.addAll(records.sleep);
  }
}

class _Request {
  final days = <DeviceDayTotals>[];
  final exercises = <ExerciseRecord>[];
  final measurements = <MeasurementRecord>[];
  final sleep = <SleepRecord>[];
  final heartRateDays = <HeartRateDay>[];
  final heartRateSamples = <HeartRateSample>[];
  final deletions = <Deletion>[];

  int get size =>
      days.length +
      exercises.length +
      measurements.length +
      sleep.length +
      heartRateDays.length +
      heartRateSamples.length +
      deletions.length;

  /// Splits into requests of at most [max] items. Measurements go first, so a
  /// day's basal metabolic rate is on the server before its totals; deletions
  /// go last. There is always at least one request, to carry the type reports.
  List<_Request> chunks(int max, int samplesMax) {
    final result = <_Request>[_Request()];
    void put<T>(List<T> items, List<T> Function(_Request) list, {int? limit}) {
      for (final item in items) {
        if (result.last.size >= (limit ?? max)) result.add(_Request());
        list(result.last).add(item);
      }
    }

    put(measurements, (r) => r.measurements);
    put(sleep, (r) => r.sleep);
    put(exercises, (r) => r.exercises);
    put(days, (r) => r.days);
    put(heartRateDays, (r) => r.heartRateDays);
    // Samples in requests of their own, many at a time.
    if (heartRateSamples.isNotEmpty && result.last.size > 0) {
      result.add(_Request());
    }
    put(heartRateSamples, (r) => r.heartRateSamples, limit: samplesMax);
    if (deletions.isNotEmpty && result.last.heartRateSamples.isNotEmpty) {
      result.add(_Request());
    }
    put(deletions, (r) => r.deletions);
    return result;
  }
}

class _Sent {
  int sent = 0;
  int created = 0;
  int updated = 0;
  int deleted = 0;
}
