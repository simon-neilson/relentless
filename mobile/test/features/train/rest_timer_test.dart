import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/features/train/rest_buzz.dart';
import 'package:relentless/features/train/rest_timer.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_rest_alerts.dart';

void main() {
  var now = DateTime.utc(2026, 11, 30, 9);
  final learned = <int>[];
  setUp(() {
    now = DateTime.utc(2026, 11, 30, 9);
    learned.clear();
  });

  Future<(ProviderContainer, FakeRestAlerts)> timer({
    bool? vibrate,
    String? pattern,
  }) async {
    final store = await phoneStorage();
    if (vibrate != null) await store.setBool(DeviceKeys.restVibrate, vibrate);
    if (pattern != null) await store.setString(DeviceKeys.restBuzz, pattern);
    final alerts = FakeRestAlerts();
    final container = ProviderContainer(
      overrides: [
        deviceStoreProvider.overrideWithValue(store),
        restAlertsProvider.overrideWithValue(alerts),
        clockProvider.overrideWithValue(() => now),
      ],
    );
    addTearDown(container.dispose);
    container
        .read(restTimerProvider.notifier)
        .start(
          seconds: 90,
          exerciseName: 'Row',
          notificationTitle: 'Rest done',
          notificationBody: 'Set 2',
          onLengthChanged: learned.add,
        );
    return (container, alerts);
  }

  test('the notification buzzes with the chosen pattern (FR-TRN-10)', () async {
    final (_, alerts) = await timer(pattern: 'heartbeat');
    expect(alerts.scheduledBuzz.single, RestBuzz.heartbeat);
  });

  test('with vibration off, the rest ends without a buzz', () async {
    final (container, alerts) = await timer(vibrate: false, pattern: 'long');
    expect(alerts.scheduledBuzz.single, isNull);
    container.read(restTimerProvider.notifier).adjust(-90);
    expect(alerts.finishedBuzz.single, isNull);
  });

  test('an unknown saved pattern falls back to the default', () async {
    final (_, alerts) = await timer(pattern: 'gone');
    expect(alerts.scheduledBuzz.single, RestBuzz.twin);
  });

  test(
    'skipping early saves the rest actually taken, to 15 s (FR-TRN-27)',
    () async {
      final (container, _) = await timer();
      now = now.add(const Duration(seconds: 52));
      container.read(restTimerProvider.notifier).skip();
      expect(learned, [45]);
      expect(container.read(restTimerProvider), isNull);
    },
  );

  test('skipping near the end, or at once, keeps the length set', () async {
    final (container, _) = await timer();
    now = now.add(const Duration(seconds: 70));
    container.read(restTimerProvider.notifier).skip();
    final (again, _) = await timer();
    now = now.add(const Duration(seconds: 5));
    again.read(restTimerProvider.notifier).skip();
    expect(learned, isEmpty);
  });
}
