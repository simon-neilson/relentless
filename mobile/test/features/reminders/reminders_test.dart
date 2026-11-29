import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/consent/consent_screen.dart';
import 'package:relentless/features/lock/lock_screen.dart';
import 'package:relentless/features/settings/settings_screen.dart';
import 'package:relentless/features/shell/app_tab.dart';
import 'package:relentless/features/shell/placeholder_tab.dart';
import 'package:relentless/features/today/today_screen.dart';
import 'package:relentless/features/trends/trends_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';
import '../../helpers/fake_notifications.dart';

const morning = 9101;
const evening = 9102;

void main() {
  /// The tab on screen.
  /// The tab on screen. Today and Trends are real screens (M6); the rest
  /// are still placeholders.
  AppTab currentTab(WidgetTester tester) {
    if (find.byType(TodayScreen).hitTestable().evaluate().isNotEmpty) {
      return AppTab.today;
    }
    if (find.byType(TrendsScreen).hitTestable().evaluate().isNotEmpty) {
      return AppTab.trends;
    }
    return tester
        .widgetList<PlaceholderTab>(find.byType(PlaceholderTab).hitTestable())
        .single
        .tab;
  }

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
        backend: FakeBackend(
          settings: {
            'reminders.morning.enabled': false,
            'reminders.evening.enabled': false,
          },
        ),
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
        backend: FakeBackend(
          settings: {
            'reminders.morning.enabled': false,
            'reminders.evening.enabled': false,
          },
        ),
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
