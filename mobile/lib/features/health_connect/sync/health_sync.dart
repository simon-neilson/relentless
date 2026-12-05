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

part 'health_sync_batch.dart';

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
///   hourly totals, for every day a change touched plus today and yesterday.
/// - **Which app counts** is the server's to settle, across syncs and phones
///   (FR-DEV-06, D74): readings, sessions and each app's totals go as each app
///   recorded them.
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
    final failed = <String>[];
    final typeErrors = <String, String>{};
    final types = await _todayTypes(status, failed, typeErrors);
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
    final (created, updated) = await _sendDays(days);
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

  /// The daily totals that are on, importable and readable; the rest go in
  /// [failed] and [typeErrors].
  Future<Set<SyncType>> _todayTypes(
    SyncStatus status,
    List<String> failed,
    Map<String, String> typeErrors,
  ) async {
    final types = <SyncType>{};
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
    return types;
  }

  /// Sends today's totals; how many were created and updated.
  Future<(int, int)> _sendDays(List<DeviceDayTotals> days) async {
    if (days.isEmpty) return (0, 0);
    _progress(SyncStep.sending, done: 0, total: 1);
    final response = await _step(
      SyncStep.sending,
      () => _timed(
        backend.send(SyncBatchRequest(days: days)),
        'sending',
        limit: sendTimeout,
      ),
    );
    return ((response.created ?? 0).toInt(), (response.updated ?? 0).toInt());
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
    final historyFrom = await _historyFrom(status, today);
    final retentionDays = status.hrRawRetentionDays ?? 30;

    final reports = <TypeReport>[];
    final failed = <String>[];
    final typeErrors = <String, String>{};
    final read = <String>[];
    final collected = _Collected();
    final readable = <SyncType, TypeStatus>{};

    final wanted = _wanted(status);
    for (final (index, (type, typeStatus)) in wanted.indexed) {
      _progress(
        SyncStep.reading,
        type: type,
        done: index,
        total: wanted.length,
      );
      final report = await _readType(
        type,
        typeStatus,
        historyFrom,
        now,
        collected,
        readable,
      );
      reports.add(report);
      if (report.error case final error?) {
        failed.add(type.name);
        typeErrors[type.name] = error;
      } else {
        read.add(type.name);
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

  /// The types that are on and importable, with their status.
  static List<(SyncType, TypeStatus)> _wanted(SyncStatus status) => [
    for (final typeStatus in status.types ?? const <TypeStatus>[])
      if (SyncType.forKey(typeStatus.key ?? '') != null &&
          typeStatus.enabled == true &&
          typeStatus.importable == true)
        (SyncType.forKey(typeStatus.key!)!, typeStatus),
  ];

  /// How far back history is read: the server's days, or fewer without the
  /// history permission.
  Future<DateTime> _historyFrom(SyncStatus status, DateTime today) async {
    var historyDays = status.historyDays ?? 365;
    if (!await source.historyGranted()) {
      historyDays = math.min(historyDays, withoutHistoryDays);
    }
    return today.subtract(Duration(days: historyDays));
  }

  /// Reads one type into [collected], from its history or its changes; the
  /// report carries its next token, or why it failed. A readable type goes
  /// in [readable].
  Future<TypeReport> _readType(
    SyncType type,
    TypeStatus typeStatus,
    DateTime historyFrom,
    DateTime now,
    _Collected collected,
    Map<SyncType, TypeStatus> readable,
  ) async {
    final bool permitted;
    try {
      permitted = await _timed(source.canRead(type), type.name);
    } catch (error) {
      return TypeReport(recordType: type.name, error: _code(error));
    }
    if (!permitted) {
      return TypeReport(recordType: type.name, error: 'not_permitted');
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
      return TypeReport(recordType: type.name, changeToken: next);
    } catch (error) {
      return TypeReport(recordType: type.name, error: _code(error));
    }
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
}
