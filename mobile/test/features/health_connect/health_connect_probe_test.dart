import 'package:flutter_test/flutter_test.dart';
import 'package:health/health.dart';
import 'package:relentless/features/health_connect/health_connect_gateway.dart';
import 'package:relentless/features/health_connect/health_connect_probe.dart';
import 'package:relentless/features/health_connect/probe_types.dart';

import '../../helpers/fake_health_connect.dart';

void main() {
  final now = DateTime(2026, 11, 29, 17);
  RecordStamp record(
    DateTime start, [
    String source = 'com.sec.android.app.shealth',
  ]) => RecordStamp(
    start: start,
    end: start.add(const Duration(minutes: 1)),
    source: source,
  );

  HealthConnectProbe probeWith(FakeHealthConnect health) =>
      HealthConnectProbe(health, clock: () => now);

  test('a type Health Connect does not share', () async {
    final result = await probeWith(FakeHealthConnect()).probe(ProbeType.steps);

    expect(result.status, ProbeStatus.notShared);
  });

  test('a shared type with no records', () async {
    final health = FakeHealthConnect(readable: {HealthDataType.WEIGHT});

    final result = await probeWith(health).probe(ProbeType.weight);

    expect(result.status, ProbeStatus.noData);
  });

  test(
    'finds the oldest and newest records, the last week, and the apps',
    () async {
      final health = FakeHealthConnect(
        readable: {HealthDataType.STEPS},
        records: {
          HealthDataType.STEPS: [
            record(DateTime(2024, 3, 3)),
            record(now.subtract(const Duration(days: 2))),
            record(
              now.subtract(const Duration(hours: 1)),
              'com.google.android.apps.fitness',
            ),
          ],
        },
      );

      final result = await probeWith(health).probe(ProbeType.steps);

      expect(result.status, ProbeStatus.hasData);
      expect(result.oldest, DateTime(2024, 3, 3));
      expect(result.newest, now.subtract(const Duration(hours: 1)));
      expect(result.lastWeek, 2);
      expect(result.sources, {
        'com.sec.android.app.shealth',
        'com.google.android.apps.fitness',
      });
    },
  );

  test('one failing type does not stop the rest', () async {
    final health = FakeHealthConnect(
      readable: {HealthDataType.STEPS, HealthDataType.HEART_RATE},
      records: {
        HealthDataType.HEART_RATE: [
          record(now.subtract(const Duration(days: 1))),
        ],
      },
      failing: {HealthDataType.STEPS},
    );

    final results = await probeWith(health)
        .run([ProbeType.steps, ProbeType.heartRate])
        .toList();

    expect(results.map((result) => result.status), [
      ProbeStatus.failed,
      ProbeStatus.hasData,
    ]);
  });

  test('the summary has dates, counts and apps, and no health values', () {
    final summary = HealthConnectProbe.summary(
      [
        ProbeResult(
          type: ProbeType.steps,
          status: ProbeStatus.hasData,
          oldest: DateTime(2024, 3, 3),
          newest: DateTime(2026, 11, 29, 16, 58),
          lastWeek: 1234,
          sources: const {'com.sec.android.app.shealth'},
        ),
        const ProbeResult(
          type: ProbeType.bloodGlucose,
          status: ProbeStatus.notShared,
        ),
      ],
      at: now,
      historyGranted: true,
    );

    expect(
      summary,
      'Relentless Health Connect probe, 29 Nov 2026 17:00\n'
      'History beyond 30 days: granted\n'
      '\n'
      'steps (default on): since 3 Mar 2024, latest 29 Nov 2026 16:58, '
      '1234 in the last 7 days, from com.sec.android.app.shealth\n'
      'bloodGlucose (default off): not shared',
    );
  });
}
