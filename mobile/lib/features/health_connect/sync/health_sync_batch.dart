part of 'health_sync.dart';

// Health sync: building the batch from what was read, and sending it, plus
// the helpers the run shares.

extension _Batch on HealthSync {
  Future<void> _addReadings(_Collected collected, _Request request) async {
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
  }

  /// Heart rate: whole days, summarised, plus raw samples kept for a while.
  /// Each day's samples go in [samplesByDay], for the exercises.
  Future<void> _addHeartRate(
    _Collected collected,
    _Request request,
    Map<DateTime, List<HcSample>> samplesByDay,
    DateTime now,
    int retentionDays,
  ) async {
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
      samples = _largerAtOnce(samples);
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

  /// Samples at the same moment from more than one app: the larger wins.
  static List<HcSample> _largerAtOnce(List<HcSample> samples) {
    final atOnce = <DateTime, HcSample>{};
    for (final sample in samples) {
      final other = atOnce[sample.at];
      if (other == null || sample.bpm > other.bpm) {
        atOnce[sample.at] = sample;
      }
    }
    if (atOnce.length == samples.length) return samples;
    return atOnce.values.toList()..sort((a, b) => a.at.compareTo(b.at));
  }

  void _addSleep(_Collected collected, _Request request) {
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
  }

  Future<_Request> _build(
    _Collected collected,
    Set<SyncType> readable,
    DateTime now,
    DateTime today,
    int retentionDays,
  ) async {
    final request = _Request();

    // Readings, sessions and each app's daily totals go as each app recorded
    // them: the server settles which of several apps' counts, across syncs and
    // phones, so every platform gets the same answer (FR-DEV-06, D74).

    await _addReadings(collected, request);

    // Heart rate: whole days, summarised, plus raw samples kept for a while.
    final samplesByDay = <DateTime, List<HcSample>>{};
    if (readable.contains(SyncType.heartRate)) {
      await _addHeartRate(collected, request, samplesByDay, now, retentionDays);
    }

    for (final exercise in collected.exercises) {
      request.exercises.add(
        await _step(
          SyncStep.reading,
          () => _exercise(exercise, readable, samplesByDay),
        ),
      );
    }

    _addSleep(collected, request);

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
        start.day + HealthSync.totalsWindowDays,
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
    // Each app's hours, by day: a year of hours looked through for every day
    // froze the app (Android's "not responding").
    final byDay = <DateTime, Map<String, Map<SyncType, List<HcTotal>>>>{};
    for (final MapEntry(key: type, value: totals) in hourly.entries) {
      for (final total in totals) {
        byDay
            .putIfAbsent(_day(total.start.toLocal()), () => {})
            .putIfAbsent(total.origins.firstOrNull ?? '', () => {})
            .putIfAbsent(type, () => [])
            .add(total);
      }
    }
    final result = <DeviceDayTotals>[];
    for (final (index, day) in days.indexed) {
      if (index % 50 == 49) await _breathe();
      final apps = byDay[day];
      if (apps == null) continue;
      result.add(
        DeviceDayTotals(
          date: _date(day),
          asOf: (now.isBefore(_next(day)) ? now : _next(day)).toUtc(),
          apps: [
            for (final MapEntry(key: app, value: totals) in apps.entries)
              _appTotals(app, totals),
          ],
        ),
      );
    }
    return result;
  }

  /// Lets the app draw a frame in the middle of long work, so the screen
  /// stays responsive.
  static Future<void> _breathe() => Future<void>.delayed(Duration.zero);

  /// One app's totals for a day: the server takes the largest of each type
  /// across apps, and never adds them up (FR-DEV-06, D74).
  static AppDayTotals _appTotals(
    String app,
    Map<SyncType, List<HcTotal>> totals,
  ) {
    double? sum(SyncType type) =>
        totals[type]?.fold<double>(0, (s, t) => s + t.value);
    final steps = sum(SyncType.steps);
    List<int>? byHour;
    if (steps != null) {
      byHour = List.filled(24, 0);
      for (final total in totals[SyncType.steps]!) {
        byHour[total.start.toLocal().hour] += total.value.round();
      }
    }
    return AppDayTotals(
      dataOrigin: app.isEmpty ? null : app,
      steps: steps?.round(),
      stepsByHour: byHour,
      totalKcal: _round(sum(SyncType.totalCalories)),
      activeKcal: _round(sum(SyncType.activeCalories)),
      distanceM: _round(sum(SyncType.distance)),
      floors: _round(sum(SyncType.floors)),
    );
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
    final chunks = request.chunks(batchSize, HealthSync.samplesBatchSize);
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
}

/// Builds a record, then again with its version: a hash of everything else
/// in it, so the server skips a record that hasn't changed.
T _versioned<T>(T Function(String version) build) {
  final draft = build('') as dynamic;
  final fields = Map<String, Object?>.of(draft.toJson() as Map<String, Object?>)
    ..remove('version');
  return build(_hash(jsonEncode(fields)));
}

/// 64-bit FNV-1a, as hex. Not for security: only to notice a change.
///
/// Native 64-bit ints wrap on overflow, which is the modulo FNV needs, so
/// this gives the same hashes as the earlier BigInt version (which was slow
/// enough, over a year of records, to freeze the app). Android only: on the
/// web, ints are doubles.
String _hash(String text) {
  var hash = 0xcbf29ce484222325;
  for (final unit in utf8.encode(text)) {
    hash = (hash ^ unit) * 0x100000001b3;
  }
  return BigInt.from(hash).toUnsigned(64).toRadixString(16).padLeft(16, '0');
}

/// Why a step failed, for the status screen.
String _reason(Object error) {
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

String _code(Object error) {
  if (error is SyncTimeout) return 'timed_out';
  final text = error.toString().toLowerCase();
  if (text.contains('rate') || text.contains('quota')) return 'rate_limited';
  if (text.contains('permission') || text.contains('security')) {
    return 'not_permitted';
  }
  return 'read_failed';
}

DateTime _day(DateTime at) => DateTime(at.year, at.month, at.day);

DateTime _next(DateTime day) => DateTime(day.year, day.month, day.day + 1);

String _date(DateTime day) =>
    '${day.year.toString().padLeft(4, '0')}-'
    '${day.month.toString().padLeft(2, '0')}-'
    '${day.day.toString().padLeft(2, '0')}';

double? _round(double? value) =>
    value == null ? null : (value * 10).round() / 10;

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
