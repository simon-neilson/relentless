import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/health_connect/sync/hc_records.dart';
import 'package:relentless/features/health_connect/sync/health_sync.dart';
import 'package:relentless/features/health_connect/sync/sync_types.dart';

import '../../../helpers/fake_health_sync.dart';

/// The sync engine against a fake Health Connect and a fake backend
/// (FR-DEV-03, FR-DEV-04, FR-DEV-06).
void main() {
  // 2 pm local time.
  final now = DateTime(2026, 11, 29, 14);
  final today = DateTime(2026, 11, 29);
  final yesterday = DateTime(2026, 11, 28);
  const samsung = 'com.sec.android.app.shealth';

  late FakeHealthSyncSource source;
  late FakeSyncBackend backend;

  HealthSync engine({int batchSize = 400}) => HealthSync(
    source: source,
    backend: backend,
    clock: () => now,
    batchSize: batchSize,
  );

  setUp(() {
    source = FakeHealthSyncSource();
    backend = FakeSyncBackend();
  });

  HcReading weight(String id, DateTime at, double kg) => HcReading(
    id: id,
    type: 'weight',
    at: at,
    value: kg,
    origin: samsung,
    device: 'Galaxy Watch7',
  );

  test('the first sync reads the history and sends a token per type', () async {
    source.readings.addAll([
      weight('w-old', today.subtract(const Duration(days: 200)), 104.0),
      weight('w-1', today.add(const Duration(hours: 7)), 101.4),
    ]);
    source.sleep.add(
      HcSleep(
        id: 's-1',
        start: yesterday.add(const Duration(hours: 22)),
        end: today.add(const Duration(hours: 6)),
        stages: [
          HcSleepStage(
            'deep',
            yesterday.add(const Duration(hours: 23)),
            today.add(const Duration(hours: 1)),
          ),
        ],
        origin: samsung,
      ),
    );

    final run = await engine().run();

    expect(run.outcome, SyncOutcome.done);
    final measurements = backend.all((b) => b.measurements);
    expect(measurements.map((m) => m.externalId), ['w-old', 'w-1']);
    expect(measurements.last.value, 101.4);
    expect(measurements.last.dataOrigin, samsung);
    expect(measurements.last.device, 'Galaxy Watch7');
    expect(measurements.last.at.isUtc, isTrue);
    final sleep = backend.all((b) => b.sleep).single;
    expect(sleep.stages!.single.stage, 'deep');
    final reports = backend.sent.last.types!;
    expect(
      reports.firstWhere((r) => r.recordType == 'weight').changeToken,
      startsWith('weight-token-'),
    );
    // Off by default, so not read at all.
    expect(reports.map((r) => r.recordType), isNot(contains('hydration')));
    expect(source.reads.where((r) => r.startsWith('hydration')), isEmpty);
  });

  test('a record that has not changed keeps its version', () async {
    source.readings.add(weight('w-1', today, 101.4));
    await engine().run();
    final first = backend.all((b) => b.measurements).single.version;

    backend.sent.clear();
    await engine().run();
    expect(backend.all((b) => b.measurements).single.version, first);

    backend.sent.clear();
    source.readings
      ..clear()
      ..add(weight('w-1', today, 101.0));
    await engine().run();
    expect(backend.all((b) => b.measurements).single.version, isNot(first));
  });

  test('later syncs read only what changed, deletions included', () async {
    backend.types = FakeSyncBackend.defaultTypes(
      tokens: {for (final type in SyncType.values) type.name: 't-${type.name}'},
    );
    source.readings.add(weight('w-unchanged', today, 99.0));
    source.changesFor['t-weight'] = HcChanges(
      records: HcRecords(readings: [weight('w-2', today, 100.8)]),
      deletedIds: const ['w-gone'],
      nextToken: 't-weight-2',
      hasMore: false,
      expired: false,
    );

    await engine().run();

    expect(backend.all((b) => b.measurements).map((m) => m.externalId), [
      'w-2',
    ]);
    expect(backend.all((b) => b.deletions).single.externalId, 'w-gone');
    expect(
      backend.sent.last.types!
          .firstWhere((r) => r.recordType == 'weight')
          .changeToken,
      't-weight-2',
    );
    expect(source.reads.where((r) => r.startsWith('weight')), isEmpty);
  });

  test('an expired token reads the type again from its last sync', () async {
    backend.types = FakeSyncBackend.defaultTypes(tokens: {'weight': 'old'});
    source.changesFor['old'] = const HcChanges(
      records: HcRecords(),
      deletedIds: [],
      nextToken: '',
      hasMore: false,
      expired: true,
    );
    source.readings.add(weight('w-1', today, 101.4));

    await engine().run();

    expect(backend.all((b) => b.measurements).single.externalId, 'w-1');
    // From the day before the last sync, in local time.
    final since = DateTime.utc(
      2026,
      11,
      28,
      20,
    ).toLocal().subtract(const Duration(days: 1));
    expect(
      source.reads.firstWhere((r) => r.startsWith('weight')),
      startsWith('weight ${DateTime(since.year, since.month, since.day)}'),
    );
  });

  test('daily totals come from Health Connect hourly totals', () async {
    source.hourly[SyncType.steps] = [
      HcTotal(today.add(const Duration(hours: 8)), 3000, origins: [samsung]),
      HcTotal(today.add(const Duration(hours: 9)), 1500, origins: [samsung]),
      HcTotal(yesterday.add(const Duration(hours: 18)), 9000),
    ];
    source.hourly[SyncType.totalCalories] = [
      HcTotal(today.add(const Duration(hours: 8)), 1200.04),
    ];

    await engine().run();

    final days = backend.all((b) => b.days);
    final todays = days.firstWhere((d) => d.date == '2026-11-29');
    final samsungs = appOf(todays, samsung);
    expect(samsungs.steps, 4500);
    expect(samsungs.stepsByHour![8], 3000);
    expect(samsungs.stepsByHour![9], 1500);
    expect(samsungs.stepsByHour!.reduce((a, b) => a + b), 4500);
    expect(samsungs.totalKcal, isNull);
    // Calories that Health Connect doesn't say the app of go as an app of
    // their own.
    expect(appOf(todays, null).totalKcal, 1200.0);
    expect(todays.steps, isNull);
    expect(todays.asOf, now.toUtc());
    final yesterdays = days.firstWhere((d) => d.date == '2026-11-28');
    expect(appOf(yesterdays, null).steps, 9000);
    expect(yesterdays.asOf, today.toUtc());
    // The history back to the setting was read, but only days with data sent.
    expect(days, hasLength(2));
  });

  test('steps from two apps go as each counted them, for the server to choose '
      '(D74)', () async {
    const phone = 'android';
    source.byApp[SyncType.steps] = [
      // Today the watch counted more; yesterday the phone did.
      HcTotal(today.add(const Duration(hours: 8)), 3000, origins: [samsung]),
      HcTotal(today.add(const Duration(hours: 9)), 2000, origins: [samsung]),
      HcTotal(today.add(const Duration(hours: 8)), 2500, origins: [phone]),
      HcTotal(today.add(const Duration(hours: 12)), 1000, origins: [phone]),
      HcTotal(
        yesterday.add(const Duration(hours: 18)),
        4000,
        origins: [samsung],
      ),
      HcTotal(yesterday.add(const Duration(hours: 10)), 6000, origins: [phone]),
    ];

    await engine().run();

    final days = backend.all((b) => b.days);
    final todays = days.firstWhere((d) => d.date == '2026-11-29');
    expect(appOf(todays, samsung).steps, 5000);
    expect(appOf(todays, samsung).stepsByHour![12], 0);
    expect(appOf(todays, phone).steps, 3500);
    expect(appOf(todays, phone).stepsByHour![12], 1000);
    final yesterdays = days.firstWhere((d) => d.date == '2026-11-28');
    expect(appOf(yesterdays, samsung).steps, 4000);
    expect(appOf(yesterdays, phone).steps, 6000);
  });

  test(
    'refreshing today reads only today\'s totals and sends no tokens',
    () async {
      source.hourly[SyncType.steps] = [
        HcTotal(today.add(const Duration(hours: 8)), 3000, origins: [samsung]),
        HcTotal(
          yesterday.add(const Duration(hours: 8)),
          9000,
          origins: [samsung],
        ),
      ];
      final seen = <SyncProgress>[];

      final run = await HealthSync(
        source: source,
        backend: backend,
        clock: () => now,
        onProgress: seen.add,
      ).refreshToday();

      expect(run.outcome, SyncOutcome.done);
      expect(run.todayOnly, isTrue);
      expect(run.readTypes, contains('steps'));
      expect(run.timings, isNotEmpty);
      final sent = backend.sent.single;
      expect(sent.days!.single.date, '2026-11-29');
      expect(sent.days!.single.apps!.single.steps, 3000);
      expect(sent.types, isNull);
      expect(source.reads, isEmpty);
    },
  );

  test('readings from two apps go as each recorded them, for the server to '
      'settle (D74)', () async {
    const phone = 'android';
    source.readings.addAll([
      weight('w-watch', today.add(const Duration(hours: 7)), 81.0),
      HcReading(
        id: 'w-phone',
        type: 'weight',
        at: today.add(const Duration(hours: 7, minutes: 10)),
        value: 81.4,
        origin: phone,
      ),
      weight('w-evening', today.add(const Duration(hours: 13)), 80.6),
    ]);

    await engine().run();

    expect(backend.all((b) => b.measurements).map((m) => m.externalId), [
      'w-watch',
      'w-phone',
      'w-evening',
    ]);
  });

  test('overlapping sleep from two apps goes as each recorded it, for the '
      'server to settle (D74)', () async {
    source.sleep.addAll([
      HcSleep(
        id: 'a',
        start: yesterday.add(const Duration(hours: 22)),
        end: today.add(const Duration(hours: 6)),
        origin: samsung,
      ),
      HcSleep(
        id: 'b',
        start: yesterday.add(const Duration(hours: 21, minutes: 30)),
        end: today.add(const Duration(hours: 6, minutes: 30)),
        origin: 'android',
      ),
    ]);

    await engine().run();

    expect(
      backend.all((b) => b.sleep).map((s) => s.externalId),
      unorderedEquals(['a', 'b']),
    );
  });

  test(
    'rereading daily totals reads their whole history despite the tokens',
    () async {
      backend.types = FakeSyncBackend.defaultTypes(
        tokens: {
          for (final type in SyncType.values) type.name: 't-${type.name}',
        },
      );
      final longAgo = today.subtract(const Duration(days: 200));
      source.hourly[SyncType.steps] = [
        HcTotal(longAgo.add(const Duration(hours: 10)), 2387),
      ];
      source.readings.add(weight('w-unchanged', today, 99.0));

      final run = await HealthSync(
        source: source,
        backend: backend,
        clock: () => now,
        rereadDailyTotals: true,
      ).run();

      expect(run.outcome, SyncOutcome.done);
      expect(backend.all((b) => b.days).single.date, '2026-05-13');
      expect(backend.all((b) => b.days).single.apps!.single.steps, 2387);
      // A new token for steps; other types still read only their changes.
      expect(
        backend.sent.last.types!
            .firstWhere((r) => r.recordType == 'steps')
            .changeToken,
        isNot('t-steps'),
      );
      expect(source.reads.where((r) => r.startsWith('weight')), isEmpty);
    },
  );

  test('a change to steps recounts the day it touched', () async {
    backend.types = FakeSyncBackend.defaultTypes(
      tokens: {for (final type in SyncType.values) type.name: 't-${type.name}'},
    );
    final fiveDaysAgo = today.subtract(const Duration(days: 5));
    source.hourly[SyncType.steps] = [
      HcTotal(fiveDaysAgo.add(const Duration(hours: 10)), 700),
    ];
    source.changesFor['t-steps'] = HcChanges(
      records: HcRecords(touched: [fiveDaysAgo.add(const Duration(hours: 10))]),
      deletedIds: const [],
      nextToken: 't-steps-2',
      hasMore: false,
      expired: false,
    );

    await engine().run();

    expect(backend.all((b) => b.days).single.date, '2026-11-24');
  });

  test(
    'heart rate is summarised per day, with raw samples only while kept',
    () async {
      backend.retentionDays = 1;
      source.samples.addAll([
        HcSample(today.add(const Duration(hours: 6)), 55),
        HcSample(today.add(const Duration(hours: 12)), 140),
        HcSample(today.add(const Duration(hours: 13)), 75),
        HcSample(today.subtract(const Duration(days: 3)), 60),
      ]);

      await engine().run();

      final todays = backend
          .all((b) => b.heartRateDays)
          .firstWhere((d) => d.date == '2026-11-29');
      expect(todays.minBpm, 55);
      expect(todays.maxBpm, 140);
      expect(todays.avgBpm, 90.0);
      expect(todays.samples, 3);
      expect(backend.all((b) => b.heartRateDays), hasLength(2));
      // Three days ago is outside the one day raw samples are kept.
      expect(backend.all((b) => b.heartRateSamples), hasLength(3));
    },
  );

  test('an exercise session carries its calories and heart rate', () async {
    final start = today.add(const Duration(hours: 9));
    source.exercises.add(
      HcExercise(
        id: 'e-1',
        start: start,
        end: start.add(const Duration(hours: 1)),
        exerciseType: 'STRENGTH_TRAINING',
        origin: samsung,
      ),
    );
    source.hourly[SyncType.totalCalories] = [HcTotal(start, 420)];
    source.samples.addAll([
      HcSample(start.add(const Duration(minutes: 10)), 110),
      HcSample(start.add(const Duration(minutes: 30)), 150),
      HcSample(start.add(const Duration(hours: 2)), 70),
    ]);

    await engine().run();

    final exercise = backend.all((b) => b.exercises).single;
    expect(exercise.totalKcal, 420);
    expect(exercise.activeKcal, isNull);
    expect(exercise.minHeartRate, 110);
    expect(exercise.maxHeartRate, 150);
    expect(exercise.avgHeartRate, 130);
  });

  test('big syncs go in batches, with the tokens only in the last', () async {
    for (var i = 0; i < 25; i++) {
      source.readings.add(
        weight('w-$i', today.subtract(Duration(days: i)), 100.0 + i / 10),
      );
    }

    await engine(batchSize: 10).run();

    expect(backend.sent.length, greaterThanOrEqualTo(3));
    expect(backend.all((b) => b.measurements), hasLength(25));
    expect(backend.sent.first.types, isEmpty);
    expect(backend.sent.last.types, isNotEmpty);
  });

  test(
    'a failed upload keeps nothing, so the next run sends it again',
    () async {
      source.readings.add(weight('w-1', today, 101.4));
      backend.failWith = StateError('offline');

      final run = await engine().run();

      expect(run.outcome, SyncOutcome.failed);
      expect(backend.sent, isEmpty);
    },
  );

  test('types without permission or that fail to read are reported', () async {
    source = FakeHealthSyncSource(
      readable: SyncType.values.toSet()..remove(SyncType.bloodPressure),
    )..failing.add(SyncType.weight);

    final run = await engine().run();

    final reports = {
      for (final r in backend.sent.last.types!) r.recordType: r.error,
    };
    expect(reports['bloodPressure'], 'not_permitted');
    expect(reports['weight'], 'rate_limited');
    expect(reports['sleep'], isNull);
    expect(run.failedTypes, containsAll(['bloodPressure', 'weight']));
  });

  test('without the history permission, only 30 days are read', () async {
    source.history = false;

    await engine().run();

    expect(
      source.reads.firstWhere((r) => r.startsWith('weight')),
      startsWith('weight ${today.subtract(const Duration(days: 30))}'),
    );
  });

  test('nothing is read or sent when Health Connect is missing', () async {
    source.available = HealthConnectAvailability.notInstalled;

    final run = await engine().run();

    expect(run.outcome, SyncOutcome.unavailable);
    expect(backend.sent, isEmpty);
  });

  group('progress and time limits', () {
    HealthSync quick(List<SyncProgress> seen) => HealthSync(
      source: source,
      backend: backend,
      clock: () => now,
      stepTimeout: const Duration(milliseconds: 50),
      sendTimeout: const Duration(milliseconds: 50),
      onProgress: seen.add,
    );

    test('reports each step, and daily totals a month at a time', () async {
      final seen = <SyncProgress>[];
      final run = await quick(seen).run();

      expect(run.outcome, SyncOutcome.done);
      expect(seen.first.step, SyncStep.starting);
      expect(seen.map((p) => p.step).toSet(), {
        SyncStep.starting,
        SyncStep.reading,
        SyncStep.heartRate,
        SyncStep.dailyTotals,
        SyncStep.sending,
      });
      final steps = [
        for (final p in seen)
          if (p.step == SyncStep.dailyTotals && p.type == SyncType.steps) p,
      ];
      // A year of history, 31 days at a time.
      expect(steps.length, 12);
      expect(seen.last.step, SyncStep.sending);
    });

    test(
      'a type whose read is stuck times out, and the rest still sync',
      () async {
        source.hanging.add(SyncType.weight);

        final run = await quick([]).run();

        expect(run.outcome, SyncOutcome.done);
        expect(run.failedTypes, contains('weight'));
        final report = backend.sent.last.types!.firstWhere(
          (r) => r.recordType == 'weight',
        );
        expect(report.error, 'timed_out');
      },
    );

    test('stuck daily totals stop the run and say where', () async {
      source.hanging.add(SyncType.steps);

      final run = await quick([]).run();

      expect(run.outcome, SyncOutcome.failed);
      expect(run.failedAt, SyncStep.dailyTotals);
      expect(run.reason, 'timed_out');
    });

    test('a stuck upload stops the run and says where', () async {
      backend.hangs = true;

      final run = await quick([]).run();

      expect(run.outcome, SyncOutcome.failed);
      expect(run.failedAt, SyncStep.sending);
      expect(run.reason, 'timed_out');
    });
  });
}

/// One app's totals in a day that was sent: null for the app Health Connect
/// didn't name.
AppDayTotals appOf(DeviceDayTotals day, String? app) =>
    day.apps!.singleWhere((a) => a.dataOrigin == app);
