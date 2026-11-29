import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/app.dart';
import 'package:relentless/features/consent/consent_screen.dart';
import 'package:relentless/features/log/day_data.dart';
import 'package:relentless/features/lock/lock_screen.dart';
import 'package:relentless/features/reminders/reminder_scheduler.dart';
import 'package:relentless/features/reminders/reminder_spec.dart';
import 'package:relentless/features/settings/settings_screen.dart';
import 'package:relentless/features/shell/app_tab.dart';
import 'package:relentless/ui/bottom_nav.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';
import '../../helpers/fake_notifications.dart';

const morning = 9101;
const evening = 9102;
const measurements = 9103;
const unlogged = 9104;

/// Every reminder switched off.
const allOff = {
  'reminders.morning.enabled': false,
  'reminders.evening.enabled': false,
  'reminders.measurements.enabled': false,
  'reminders.unlogged.enabled': false,
};

void main() {
  // The tab the bottom bar shows as current, whether or not it's still a
  // placeholder.
  AppTab currentTab(WidgetTester tester) =>
      AppTab.values[tester
          .widget<BottomNav>(find.byType(BottomNav))
          .currentIndex];

  Future<void> openSettings(WidgetTester tester) async {
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();
    expect(find.byType(SettingsScreen), findsOneWidget);
  }

  /// Leaves the app and comes back, as after a trip to Android's settings.
  Future<void> switchAwayAndBack(WidgetTester tester) async {
    for (final state in [
      AppLifecycleState.inactive,
      AppLifecycleState.hidden,
      AppLifecycleState.paused,
      AppLifecycleState.hidden,
      AppLifecycleState.inactive,
      AppLifecycleState.resumed,
    ]) {
      tester.binding.handleAppLifecycleStateChanged(state);
    }
    await tester.settle();
  }

  (int hour, int minute) timeOf(FakeNotificationGateway gateway, int id) {
    final at = gateway.scheduled[id]!.firstAt;
    return (at.hour, at.minute);
  }

  group('scheduling', () {
    testWidgets('start-up schedules the reminders the settings ask for', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway();
      await tester.pumpApp(
        notifications: notifications,
        backend: FakeBackend(settings: {'reminders.morning.minuteOfDay': 375}),
      );
      await tester.skipSplash();

      expect(notifications.scheduled.keys, [morning, evening]);
      expect(timeOf(notifications, morning), (6, 15));
      expect(timeOf(notifications, evening), (20, 30));
      expect(
        notifications.scheduled[morning]!.firstAt.location.name,
        'Australia/Sydney',
      );
      expect(notifications.notificationPrompts, 0);
    });

    testWidgets('no health details reach the lock screen by default '
        '(FR-NOT-02)', (tester) async {
      final notifications = FakeNotificationGateway();
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();

      expect(
        notifications.scheduled.values.map((r) => r.showOnLockScreen),
        everyElement(isFalse),
      );
    });

    testWidgets('offline, the settings kept on the phone are used', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend();
      backend.handlers['GET /api/v1/settings'] = (_) =>
          FakeBackend.problem(503, 'Unavailable');
      await tester.pumpApp(notifications: notifications, backend: backend);
      await tester.skipSplash();

      expect(notifications.scheduled.keys, [morning, evening]);
      expect(timeOf(notifications, morning), (7, 0));
    });

    testWidgets('nothing is scheduled before onboarding is done', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway(allowed: false);
      await tester.pumpApp(
        notifications: notifications,
        consentsComplete: false,
      );
      await tester.skipSplash();

      expect(find.byType(ConsentScreen), findsOneWidget);
      expect(notifications.scheduled, isEmpty);
      expect(notifications.notificationPrompts, 0);
    });

    testWidgets('signing out cancels them', (tester) async {
      final notifications = FakeNotificationGateway();
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();
      expect(notifications.scheduled, isNotEmpty);

      await openSettings(tester);
      await tester.tapText('Sign out');

      expect(notifications.scheduled, isEmpty);
    });

    testWidgets('nobody signed in: nothing is scheduled', (tester) async {
      final notifications = FakeNotificationGateway();
      await tester.pumpApp(notifications: notifications, signedIn: false);
      await tester.skipSplash();

      expect(notifications.scheduled, isEmpty);
    });
  });

  group('the notification permission', () {
    testWidgets('is asked for once, the first time there is a reminder to '
        'show', (tester) async {
      final notifications = FakeNotificationGateway(allowed: false);
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();

      expect(notifications.notificationPrompts, 1);
      expect(notifications.allowed, isTrue);

      // Refused later in Android's settings: the app doesn't ask again.
      notifications.allowed = false;
      await switchAwayAndBack(tester);
      expect(notifications.notificationPrompts, 1);
    });

    testWidgets('is not asked for over the lock screen', (tester) async {
      final notifications = FakeNotificationGateway(allowed: false);
      final deviceAuth = FakeDeviceAuth(succeeds: false);
      await tester.pumpApp(
        notifications: notifications,
        lockEnabled: true,
        deviceAuth: deviceAuth,
      );
      await tester.skipSplash();
      expect(find.byType(LockScreen), findsOneWidget);
      expect(notifications.notificationPrompts, 0);

      deviceAuth.succeeds = true;
      await tester.tap(find.text('Unlock'));
      await tester.settle();

      expect(notifications.notificationPrompts, 1);
    });

    testWidgets('is not asked for when every reminder is off', (tester) async {
      final notifications = FakeNotificationGateway(allowed: false);
      await tester.pumpApp(
        notifications: notifications,
        backend: FakeBackend(settings: allOff),
      );
      await tester.skipSplash();

      expect(notifications.notificationPrompts, 0);
      expect(notifications.scheduled, isEmpty);
    });

    testWidgets('Settings says when notifications are off, and how to allow '
        'them', (tester) async {
      final notifications = FakeNotificationGateway(
        allowed: false,
        grantsWhenAsked: false,
      );
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();
      await openSettings(tester);

      expect(find.text('Notifications are off'), findsOneWidget);

      // Android no longer shows its prompt: point at its settings instead.
      await tester.tap(find.text('Allow'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 750));
      expect(
        find.text(
          "Notifications are still off. You can allow them in Android's "
          'settings.',
        ),
        findsOneWidget,
      );
      await tester.tap(find.text('Open settings'));
      await tester.settle();
      expect(notifications.settingsScreens, 1);

      // Allowed there: the warning goes when the app comes back.
      notifications.allowed = true;
      await switchAwayAndBack(tester);
      expect(find.text('Notifications are off'), findsNothing);
    });

    testWidgets('turning a reminder on asks, if notifications are off', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway(
        allowed: false,
        grantsWhenAsked: false,
      );
      await tester.pumpApp(
        notifications: notifications,
        backend: FakeBackend(settings: allOff),
      );
      await tester.skipSplash();
      await openSettings(tester);
      expect(find.text('Notifications are off'), findsNothing);

      notifications.grantsWhenAsked = true;
      await tester.tap(find.text('Morning briefing'));
      await tester.settle();

      expect(notifications.notificationPrompts, 1);
      expect(notifications.scheduled.keys, [morning]);
      expect(find.text('Notifications are off'), findsNothing);
    });
  });

  group('Settings', () {
    Future<(FakeBackend, FakeNotificationGateway)> open(
      WidgetTester tester, {
      FakeNotificationGateway? notifications,
    }) async {
      final gateway = notifications ?? FakeNotificationGateway();
      final backend = await tester.pumpApp(notifications: gateway);
      await tester.skipSplash();
      await openSettings(tester);
      return (backend, gateway);
    }

    testWidgets('shows each reminder with its switch and time', (tester) async {
      await open(tester);

      expect(find.text('REMINDERS'), findsOneWidget);
      expect(find.text('Morning briefing'), findsOneWidget);
      expect(find.text('7:00 AM'), findsOneWidget);
      expect(find.text('Evening nudge'), findsOneWidget);
      expect(find.text('8:30 PM'), findsOneWidget);
      expect(find.text('Notifications are off'), findsNothing);
      expect(find.text('Reminders may run late'), findsNothing);
    });

    testWidgets('switching a reminder off saves it and cancels it', (
      tester,
    ) async {
      final (backend, notifications) = await open(tester);

      await tester.tap(find.text('Evening nudge'));
      await tester.settle();

      expect(backend.sentTo('PATCH /api/v1/settings').single.body, {
        'reminders.evening.enabled': false,
      });
      expect(notifications.scheduled.keys, [morning]);
      expect(find.text('8:30 PM'), findsNothing);
    });

    testWidgets('a new time is saved, and the reminder moves to it', (
      tester,
    ) async {
      final (backend, notifications) = await open(tester);

      await tester.tap(find.text('7:00 AM'));
      await tester.pumpAndSettle();
      expect(find.text('Morning briefing reminder'), findsOneWidget);
      // Type the time instead of dragging the clock's hand.
      await tester.tap(find.byTooltip('Switch to text input mode'));
      await tester.pumpAndSettle();
      await tester.enterText(find.byType(TextField).first, '6');
      await tester.enterText(find.byType(TextField).last, '45');
      await tester.tap(find.text('OK'));
      await tester.settle();

      expect(backend.sentTo('PATCH /api/v1/settings').single.body, {
        'reminders.morning.minuteOfDay': 405,
      });
      expect(find.text('6:45 AM'), findsOneWidget);
      expect(timeOf(notifications, morning), (6, 45));
      expect(timeOf(notifications, evening), (20, 30));
    });

    testWidgets('opting in to details shows reminders on the lock screen '
        '(FR-NOT-02)', (tester) async {
      final (backend, notifications) = await open(tester);

      await tester.tapText('Details on the lock screen');

      expect(backend.sentTo('PATCH /api/v1/settings').single.body, {
        'reminders.lockScreenDetails': true,
      });
      expect(
        notifications.scheduled.values.map((r) => r.showOnLockScreen),
        everyElement(isTrue),
      );
    });

    testWidgets('a change the server refuses is not applied', (tester) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend();
      backend.handlers['PATCH /api/v1/settings'] = (_) =>
          FakeBackend.problem(503, 'Unavailable');
      await tester.pumpApp(notifications: notifications, backend: backend);
      await tester.skipSplash();
      await openSettings(tester);

      await tester.tap(find.text('Evening nudge'));
      await tester.settle();

      expect(notifications.scheduled.keys, [morning, evening]);
      expect(find.text('8:30 PM'), findsOneWidget);
    });

    testWidgets('says when reminders may run late, and opens Android\'s '
        'screen to fix it', (tester) async {
      final (_, notifications) = await open(
        tester,
        notifications: FakeNotificationGateway(exactAllowed: false),
      );
      expect(
        notifications.scheduled.values.map((r) => r.exact),
        everyElement(isFalse),
      );

      await tester.tapText('Reminders may run late');
      expect(notifications.exactAlarmScreens, 1);

      // Allowed there: back in the app, the reminders become exact.
      notifications.exactAllowed = true;
      await switchAwayAndBack(tester);

      expect(find.text('Reminders may run late'), findsNothing);
      expect(
        notifications.scheduled.values.map((r) => r.exact),
        everyElement(isTrue),
      );
    });
  });

  group('measurements and unlogged days', () {
    final today = DateUtils.dateOnly(DateTime.now());
    DateTime daysAgo(int days) => today.subtract(Duration(days: days));
    String date(DateTime day) =>
        '${day.year}-${day.month.toString().padLeft(2, '0')}-'
        '${day.day.toString().padLeft(2, '0')}';

    testWidgets('a measurement reminder for types taken by hand, none for '
        'ones a device syncs', (tester) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend()
        ..measurement('waist', 'Waist', daysAgo(2))
        ..measurement('weight', 'Weight', daysAgo(1), fromDevice: true);
      await tester.pumpApp(notifications: notifications, backend: backend);
      await tester.skipSplash();

      expect(notifications.scheduled.keys, [morning, evening, measurements]);
      expect(timeOf(notifications, measurements), (7, 15));
      expect(notifications.scheduled[measurements]!.repeats, isTrue);
      expect(
        notifications.scheduled[measurements]!.body,
        "Tap to log today's measurements.",
      );
    });

    testWidgets('no measurement reminder when only a device sends them', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend()
        ..measurement('weight', 'Weight', daysAgo(1), fromDevice: true);
      await tester.pumpApp(notifications: notifications, backend: backend);
      await tester.skipSplash();

      expect(notifications.scheduled.keys, [morning, evening]);
    });

    testWidgets('a prompt, shown once, when recent days have nothing logged', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend(
        settings: {'reminders.lockScreenDetails': true},
      );
      backend.profile['createdAt'] = '2026-01-01T00:00:00Z';
      backend.unloggedDates.addAll([date(daysAgo(1)), date(daysAgo(3))]);
      await tester.pumpApp(notifications: notifications, backend: backend);
      await tester.skipSplash();

      final prompt = notifications.scheduled[unlogged]!;
      expect(prompt.repeats, isFalse);
      expect((prompt.firstAt.hour, prompt.firstAt.minute), (12, 0));
      expect(
        prompt.body,
        '2 recent days have nothing logged. Tell your coach roughly what '
        'happened.',
      );
      expect(prompt.showOnLockScreen, isTrue);
    });

    testWidgets('logging anywhere in the app moves them on', (tester) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend()..measurement('waist', 'Waist', daysAgo(2));
      backend.profile['createdAt'] = '2026-01-01T00:00:00Z';
      backend.unloggedDates.add(date(daysAgo(1)));
      final container = await _pumpWithContainer(
        tester,
        notifications: notifications,
        backend: backend,
      );
      expect(notifications.scheduled.keys, contains(unlogged));

      // Today's waist, and yesterday back-filled.
      backend
        ..measurement('waist', 'Waist', today)
        ..unloggedDates.clear();
      // What a log, an undo or a committed back-fill does.
      container.read(entriesChangedProvider.notifier).changed();
      await tester.settle();

      expect(notifications.scheduled.keys, [morning, evening, measurements]);
      // Done for today: it starts again tomorrow.
      final stored = container.read(reminderSchedulerProvider).storedSpecs;
      expect(
        stored
            .singleWhere((spec) => spec.kind == ReminderKind.measurements)
            .skipToday,
        isTrue,
      );
    });

    testWidgets('offline, the ones scheduled last time are kept', (
      tester,
    ) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend()..measurement('waist', 'Waist', daysAgo(2));
      final store = await phoneStorage();
      await tester.pumpApp(
        notifications: notifications,
        backend: backend,
        store: store,
      );
      await tester.skipSplash();
      expect(notifications.scheduled.keys, contains(measurements));

      // The next start, with no API.
      final offline = FakeBackend();
      offline.handlers['GET /api/v1/entries'] = (_) =>
          FakeBackend.problem(503, 'Unavailable');
      offline.handlers['GET /api/v1/settings'] = (_) =>
          FakeBackend.problem(503, 'Unavailable');
      final fresh = FakeNotificationGateway();
      await tester.pumpWidget(const SizedBox());
      await tester.pumpApp(
        notifications: fresh,
        backend: offline,
        store: store,
      );
      await tester.skipSplash();

      expect(fresh.scheduled.keys, [morning, evening, measurements]);
    });

    testWidgets('each has a switch and a time in Settings', (tester) async {
      final notifications = FakeNotificationGateway();
      final backend = FakeBackend()..measurement('waist', 'Waist', daysAgo(2));
      await tester.pumpApp(notifications: notifications, backend: backend);
      await tester.skipSplash();
      await openSettings(tester);

      expect(find.text('7:15 AM'), findsOneWidget);
      await tester.tapText('Measurements');

      expect(backend.sentTo('PATCH /api/v1/settings').single.body, {
        'reminders.measurements.enabled': false,
      });
      expect(notifications.scheduled.keys, [morning, evening]);
      expect(find.text('7:15 AM'), findsNothing);

      await tester.tapText('Days with nothing logged');
      expect(backend.sentTo('PATCH /api/v1/settings').last.body, {
        'reminders.unlogged.enabled': false,
      });
    });
  });

  group('tapping a reminder', () {
    testWidgets('the morning one opens the briefing', (tester) async {
      final notifications = FakeNotificationGateway();
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();
      expect(currentTab(tester), AppTab.today);

      notifications.tap('morning');
      await tester.settle();

      expect(currentTab(tester), AppTab.coach);
    });

    testWidgets('the evening one opens the log, from a cold start too', (
      tester,
    ) async {
      await tester.pumpApp(
        notifications: FakeNotificationGateway(launchedBy: 'evening'),
      );
      await tester.skipSplash();

      expect(currentTab(tester), AppTab.log);
    });

    testWidgets('the measurement one readies the log for them', (tester) async {
      final notifications = FakeNotificationGateway();
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();

      notifications.tap('measurements');
      await tester.settle();

      expect(currentTab(tester), AppTab.log);
      expect(find.text('Measurements today: '), findsOneWidget);
    });

    testWidgets('the unlogged-day one offers to fill the day in, from a cold '
        'start too', (tester) async {
      final yesterday = DateUtils.dateOnly(DateTime.now())
          .subtract(const Duration(days: 1));
      final backend = FakeBackend()
        ..unloggedDates.add(yesterday.toIso8601String().substring(0, 10));
      await tester.pumpApp(
        backend: backend,
        notifications: FakeNotificationGateway(launchedBy: 'unlogged'),
      );
      await tester.skipSplash();
      await tester.settle();

      expect(currentTab(tester), AppTab.log);
      expect(find.text('Roughly: '), findsOneWidget);
    });

    testWidgets("a notification that isn't a reminder goes nowhere", (
      tester,
    ) async {
      final notifications = FakeNotificationGateway(launchedBy: 'rest-timer');
      await tester.pumpApp(notifications: notifications);
      await tester.skipSplash();
      notifications.tap('rest-timer');
      await tester.settle();

      expect(currentTab(tester), AppTab.today);
    });
  });
}

/// Like [AppHarness.pumpApp], past the splash, handing back the providers.
Future<ProviderContainer> _pumpWithContainer(
  WidgetTester tester, {
  required FakeNotificationGateway notifications,
  required FakeBackend backend,
}) async {
  await tester.pumpApp(notifications: notifications, backend: backend);
  await tester.skipSplash();
  return ProviderScope.containerOf(tester.element(find.byType(RelentlessApp)));
}
