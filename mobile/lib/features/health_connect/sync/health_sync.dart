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
    this.failedAt,
    this.reason,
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

  /// Where a failed run stopped, and why: `timed_out`, `rate_limited`,
  /// `not_permitted`, `server` or `failed`.
  final SyncStep? failedAt;
  final String? reason;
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
/// - **Daily totals** (steps, calories, distance, floors) come from Health
///   Connect's hourly totals, which remove the overlap between apps, for every
///   day a change touched plus today and yesterday. Raw records are never added
///   up, except floors, which have no Health Connect total.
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
    this.batchSize = 400,
    this.stepTimeout = const Duration(seconds: 90),
    this.onProgress,
  }) : _clock = clock ?? DateTime.now;

  final HealthSyncSource source;
  final SyncBackend backend;
  final DateTime Function() _clock;

  /// The most items (records, days, samples, deletions) in one request.
  final int batchSize;

  /// The longest any one Health Connect read or server request may take. A
  /// call that takes longer stops the run (or that type's read) as timed out,
  /// rather than leaving it spinning.
  final Duration stepTimeout;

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
  Future<T> _timed<T>(Future<T> call, String what) =>
      call.timeout(stepTimeout, onTimeout: () => throw SyncTimeout(what));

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

  Future<SyncRun> run() async {
    final now = _clock();
    _progress(SyncStep.starting);
    try {
      return await _run(now);
    } on _StepFailed catch (failure) {
      return SyncRun(
        at: now,
        outcome: SyncOutcome.failed,
        failedAt: failure.step,
        reason: _reason(failure.error),
      );
    }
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
        continue;
      }
      if (!permitted) {
        reports.add(TypeReport(recordType: type.name, error: 'not_permitted'));
        failed.add(type.name);
        continue;
      }
      readable[type] = typeStatus;
      try {
        final token = typeStatus.changeToken;
        final String next;
        if (token == null || token.isEmpty) {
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
      } catch (error) {
        reports.add(TypeReport(recordType: type.name, error: _code(error)));
        failed.add(type.name);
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

    for (final reading in collected.readings) {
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
        final samples = (await _step(
          SyncStep.heartRate,
          () => _timed(
            source.read(SyncType.heartRate, day, _next(day)),
            'heart rate',
          ),
        )).samples;
        samplesByDay[day] = samples;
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
          await _timed(source.hourlyTotals(type, from, to), type.name),
        );
      }
    }
    final wanted = days.toSet();
    final result = <DeviceDayTotals>[];
    for (final day in days) {
      if (!wanted.contains(day)) continue;
      double? sum(SyncType type) {
        final totals = hourly[type]
            ?.where((t) => _day(t.start.toLocal()) == day)
            .toList();
        if (totals == null || totals.isEmpty) return null;
        return totals.fold<double>(0, (s, t) => s + t.value);
      }

      final origins = <String>{
        for (final totals in hourly.values)
          for (final total in totals)
            if (_day(total.start.toLocal()) == day) ...total.origins,
      };
      final steps = sum(SyncType.steps);
      List<int>? byHour;
      if (steps != null) {
        byHour = List.filled(24, 0);
        for (final total in hourly[SyncType.steps]!) {
          final local = total.start.toLocal();
          if (_day(local) == day) {
            byHour[local.hour] += total.value.round();
          }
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
    final chunks = request.chunks(batchSize);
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
  static String _hash(String text) {
    var hash = BigInt.parse('cbf29ce484222325', radix: 16);
    final prime = BigInt.parse('100000001b3', radix: 16);
    final mask = (BigInt.one << 64) - BigInt.one;
    for (final unit in utf8.encode(text)) {
      hash = ((hash ^ BigInt.from(unit)) * prime) & mask;
    }
    return hash.toRadixString(16).padLeft(16, '0');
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
  List<_Request> chunks(int max) {
    final result = <_Request>[_Request()];
    void put<T>(List<T> items, List<T> Function(_Request) list) {
      for (final item in items) {
        if (result.last.size >= max) result.add(_Request());
        list(result.last).add(item);
      }
    }

    put(measurements, (r) => r.measurements);
    put(sleep, (r) => r.sleep);
    put(exercises, (r) => r.exercises);
    put(days, (r) => r.days);
    put(heartRateDays, (r) => r.heartRateDays);
    put(heartRateSamples, (r) => r.heartRateSamples);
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
