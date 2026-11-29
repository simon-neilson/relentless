import 'dart:ui';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/reminders/reminder_facts.dart';
import 'package:relentless/features/reminders/reminder_scheduler.dart';
import 'package:relentless/features/reminders/reminder_settings.dart';
import 'package:relentless/features/reminders/reminder_spec.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import '../../helpers/app_harness.dart';
import '../../helpers/fake_notifications.dart';

void main() {
  // Before the groups below look timezones up.
  tzdata.initializeTimeZones();

  final l10n = lookupAppLocalizations(const Locale('en'));
  final both = buildReminderSpecs(const ReminderSettings(), l10n);
  const morning = 9101;
  const evening = 9102;

  late FakeNotificationGateway gateway;
  late SharedPreferencesWithCache store;
  late String zone;
  late DateTime now;

  ReminderScheduler scheduler() => ReminderScheduler(
    gateway: gateway,
    store: store,
    timezone: () async => zone,
    clock: () => now,
  );

  setUp(() async {
    gateway = FakeNotificationGateway();
    store = await phoneStorage();
    zone = 'Australia/Sydney';
    // 10:00 am in Sydney (UTC+11 in November).
    now = DateTime.utc(2026, 11, 29, 23);
  });

  group('the next time the clock reads a given minute', () {
    final sydney = tz.getLocation('Australia/Sydney');
    final tenAm = tz.TZDateTime(sydney, 2026, 11, 30, 10);

    test('later today', () {
      expect(
        ReminderScheduler.nextAt(20 * 60 + 30, tenAm),
        tz.TZDateTime(sydney, 2026, 11, 30, 20, 30),
      );
    });

    test('tomorrow, once it has passed today', () {
      expect(
        ReminderScheduler.nextAt(7 * 60, tenAm),
        tz.TZDateTime(sydney, 2026, 12, 1, 7),
      );
    });

    test('tomorrow, at that very minute', () {
      expect(
        ReminderScheduler.nextAt(10 * 60, tenAm),
        tz.TZDateTime(sydney, 2026, 12, 1, 10),
      );
    });

    test('keeps the time on the clock when daylight saving starts', () {
      // Sydney's clocks go forward at 2:00 am on Sunday 4 October 2026.
      final saturday = tz.TZDateTime(sydney, 2026, 10, 3, 8);
      final next = ReminderScheduler.nextAt(7 * 60, saturday);

      expect((next.day, next.hour, next.minute), (4, 7, 0));
      expect(next.difference(saturday), const Duration(hours: 22));
    });

    test('across the end of a month', () {
      expect(
        ReminderScheduler.nextAt(
          7 * 60,
          tz.TZDateTime(sydney, 2026, 12, 31, 9),
        ),
        tz.TZDateTime(sydney, 2027, 1, 1, 7),
      );
    });
  });

  test(
    'schedules each reminder at its time in the phone\'s timezone',
    () async {
      await scheduler().apply(both);

      final sydney = tz.getLocation('Australia/Sydney');
      expect(gateway.scheduled.keys, [morning, evening]);
      expect(
        gateway.scheduled[morning]!.firstAt,
        tz.TZDateTime(sydney, 2026, 12, 1, 7),
      );
      expect(
        gateway.scheduled[evening]!.firstAt,
        tz.TZDateTime(sydney, 2026, 11, 30, 20, 30),
      );
      expect(gateway.scheduled[morning]!.firstAt.location.name, zone);
      expect(gateway.scheduled[morning]!.payload, 'morning');
      expect(gateway.scheduled[evening]!.channelId, 'reminders.evening');
    },
  );

  test('exact when Android allows exact alarms, inexact when not', () async {
    await scheduler().apply(both);
    expect(gateway.scheduled.values.map((r) => r.exact), everyElement(isTrue));

    gateway.exactAllowed = false;
    await scheduler().apply(both);
    expect(gateway.scheduled.values.map((r) => r.exact), everyElement(isFalse));
  });

  test('falls back to inexact if Android refuses an exact alarm', () async {
    gateway.refusesExact = true;

    await scheduler().apply(both);

    expect(gateway.scheduled.keys, [morning, evening]);
    expect(gateway.scheduled.values.map((r) => r.exact), everyElement(isFalse));
  });

  test('cancels a reminder that is no longer wanted', () async {
    await scheduler().apply(both);
    gateway.calls.clear();

    await scheduler().apply([both.last]);

    expect(gateway.calls, ['cancel $morning', 'schedule $evening']);
    expect(gateway.scheduled.keys, [evening]);
  });

  test('clearing cancels everything and forgets it', () async {
    await scheduler().apply(both);

    await scheduler().clear();
    expect(gateway.scheduled, isEmpty);

    gateway.calls.clear();
    await scheduler().reschedule();
    expect(gateway.calls, isEmpty);
  });

  test('never touches notifications that are not reminders', () async {
    await scheduler().apply(both);
    await scheduler().clear();

    expect(gateway.calls.where((call) => call.startsWith('cancel')), [
      'cancel $morning',
      'cancel $evening',
    ]);
  });

  test('a reminder already done today starts tomorrow', () async {
    // 10:00 am: 7:15 has passed, 8:30 pm hasn't.
    final evening = both.last;
    final skip = ReminderSpec(
      kind: evening.kind,
      minuteOfDay: evening.minuteOfDay,
      title: evening.title,
      body: evening.body,
      channelName: evening.channelName,
      showOnLockScreen: false,
      skipToday: true,
    );

    await scheduler().apply([skip]);

    final sydney = tz.getLocation('Australia/Sydney');
    expect(
      gateway.scheduled[evening.id]!.firstAt,
      tz.TZDateTime(sydney, 2026, 12, 1, 20, 30),
    );
  });

  test('a one-off is scheduled once, and never again from storage', () async {
    final once = buildReminderSpecs(
      const ReminderSettings(morningEnabled: false, eveningEnabled: false),
      l10n,
      facts: const ReminderFacts(unloggedDays: 2),
    );
    await scheduler().apply([...both, ...once]);
    expect(gateway.scheduled[9104]!.repeats, isFalse);
    expect(gateway.scheduled[morning]!.repeats, isTrue);

    // A timezone change: the one-off may have shown already, so it's left
    // for the app to work out again.
    zone = 'Australia/Perth';
    await scheduler().rescheduleIfStale();
    expect(gateway.scheduled.keys, [morning, evening]);
  });

  group('when the app comes back', () {
    test('nothing is rescheduled if nothing changed', () async {
      await scheduler().apply(both);
      gateway.calls.clear();

      expect(await scheduler().rescheduleIfStale(), isFalse);
      expect(gateway.calls, isEmpty);
    });

    test('a new timezone moves the reminders to it', () async {
      await scheduler().apply(both);

      // Sydney to Perth, three hours behind: it's 7:00 am there.
      zone = 'Australia/Perth';
      expect(await scheduler().rescheduleIfStale(), isTrue);

      final perth = tz.getLocation('Australia/Perth');
      expect(
        gateway.scheduled[morning]!.firstAt,
        tz.TZDateTime(perth, 2026, 12, 1, 7),
      );
      expect(
        gateway.scheduled[evening]!.firstAt,
        tz.TZDateTime(perth, 2026, 11, 30, 20, 30),
      );
      expect(await scheduler().rescheduleIfStale(), isFalse);
    });

    test('exact alarms being allowed makes the reminders exact', () async {
      gateway.exactAllowed = false;
      await scheduler().apply(both);

      gateway.exactAllowed = true;
      expect(await scheduler().rescheduleIfStale(), isTrue);

      expect(
        gateway.scheduled.values.map((r) => r.exact),
        everyElement(isTrue),
      );
    });

    test('nothing to do when no reminders are on', () async {
      await scheduler().apply(const []);
      zone = 'Australia/Perth';

      expect(await scheduler().rescheduleIfStale(), isFalse);
    });
  });

  test('the plan is kept on the phone, so it can be scheduled again without '
      'the app', () async {
    await scheduler().apply(both);
    expect(store.getString(DeviceKeys.reminderPlan), isNotNull);

    // As the timezone receiver does: a fresh start, with only the store.
    final fresh = FakeNotificationGateway();
    zone = 'Europe/London';
    final changed = await ReminderScheduler(
      gateway: fresh,
      store: store,
      timezone: () async => zone,
      clock: () => now,
    ).rescheduleIfStale();

    expect(changed, isTrue);
    expect(fresh.scheduled.keys, [morning, evening]);
    expect(fresh.scheduled[morning]!.firstAt.location.name, 'Europe/London');
    expect(fresh.scheduled[morning]!.title, both.first.title);
  });

  test('a stored plan that cannot be read counts as no plan', () async {
    await store.setString(DeviceKeys.reminderPlan, 'not json');

    expect(await scheduler().rescheduleIfStale(), isFalse);
    await scheduler().apply(both);
    expect(gateway.scheduled.keys, [morning, evening]);
  });

  test('a timezone the phone names but the app does not know still gets the '
      'right time today', () async {
    zone = 'Mars/Olympus_Mons';
    now = DateTime(2026, 11, 30, 10);

    await scheduler().apply(both);

    final first = gateway.scheduled[evening]!.firstAt;
    // A zone Android knows by name, at the instant the phone's clock reads
    // 8:30 pm.
    expect(first.location, tz.UTC);
    expect(first.isAtSameMomentAs(DateTime(2026, 11, 30, 20, 30)), isTrue);
  });
}
