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
        clockProvider.overrideWithValue(() => DateTime.utc(2026, 11, 30, 9)),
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
}
