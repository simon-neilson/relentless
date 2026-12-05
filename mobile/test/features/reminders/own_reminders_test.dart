import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/reminders/reminder_spec.dart';
import 'package:relentless/features/settings/structure/category_screen.dart';
import 'package:relentless/features/shell/app_tab.dart';
import 'package:relentless/routing/app_routes.dart';
import 'package:relentless/ui/bottom_nav.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_notifications.dart';

/// Reminders of your own and quiet hours (FR-NOT-03, FR-NOT-04). Made-up
/// names and times.
void main() {
  const weekdays = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'];
  const everyDay = [...weekdays, 'SATURDAY', 'SUNDAY'];

  Map<String, Object?> reminder(
    String id,
    String name,
    int minute, {
    List<String> days = everyDay,
    String? tie,
    String? tieId,
  }) => {
    'id': id,
    'name': name,
    'days': days,
    'minuteOfDay': minute,
    'tie': tie,
    'tieId': tieId,
  };

  AppTab currentTab(WidgetTester tester) =>
      AppTab.values[tester
          .widget<BottomNav>(find.byType(BottomNav))
          .currentIndex];

  Future<void> openSettings(WidgetTester tester) async {
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Notifications'));
    await tester.pumpAndSettle();
    expect(find.byType(SettingsCategoryScreen), findsOneWidget);
  }

  Future<void> scrollTo(WidgetTester tester, Finder finder) async {
    await tester.scrollUntilVisible(
      finder,
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.pumpAndSettle();
  }

  testWidgets('yours are scheduled on their days, under their name', (
    tester,
  ) async {
    final notifications = FakeNotificationGateway();
    final backend = FakeBackend()
      ..ownReminders.add(
        reminder('r1', 'Eye exercises', 18 * 60, days: weekdays),
      );
    await tester.pumpApp(notifications: notifications, backend: backend);
    await tester.skipSplash();

    expect(
      notifications.scheduled.keys,
      containsAll([9101, 9102, 9181, 9182, 9183, 9184, 9185]),
    );
    expect(notifications.scheduled.containsKey(9186), isFalse);
    final monday = notifications.scheduled[9181]!;
    expect(monday.title, 'Eye exercises');
    expect(monday.weekly, isTrue);
    expect(monday.firstAt.weekday, DateTime.monday);
    expect((monday.firstAt.hour, monday.firstAt.minute), (18, 0));
    // Its name stays off the lock screen unless details are allowed.
    expect(monday.showOnLockScreen, isFalse);
  });

  testWidgets('one added in Settings is saved to the account and scheduled', (
    tester,
  ) async {
    final notifications = FakeNotificationGateway();
    final backend = FakeBackend();
    await tester.pumpApp(notifications: notifications, backend: backend);
    await tester.skipSplash();
    await openSettings(tester);

    await scrollTo(tester, find.byKey(const ValueKey('ownReminder.add')));
    await tester.tap(find.byKey(const ValueKey('ownReminder.add')));
    await tester.pumpAndSettle();
    await tester.enterText(
      find.byKey(const ValueKey('ownReminder.name')),
      'Read',
    );
    // Not at the weekend.
    for (final day in ['day.6', 'day.7']) {
      await tester.ensureVisible(find.byKey(ValueKey(day)));
      await tester.tap(find.byKey(ValueKey(day)));
      await tester.pump();
    }
    await tester.tap(find.byKey(const ValueKey('ownReminder.save')));
    await tester.settle();

    final sent = backend.sentTo('POST /api/v1/reminders').single.body! as Map;
    expect(sent['name'], 'Read');
    expect(sent['days'], weekdays);
    expect(sent['minuteOfDay'], 18 * 60);
    expect(find.text('Read'), findsOneWidget);
    expect(find.text('Weekdays at 6:00 PM'), findsOneWidget);
    expect(notifications.scheduled[9181]!.title, 'Read');
  });

  testWidgets('one is changed, then removed', (tester) async {
    final notifications = FakeNotificationGateway();
    final backend = FakeBackend()
      ..ownReminders.add(reminder('r1', 'Eye exercises', 18 * 60));
    await tester.pumpApp(notifications: notifications, backend: backend);
    await tester.skipSplash();
    expect(notifications.scheduled.containsKey(9180), isTrue);
    await openSettings(tester);

    await scrollTo(tester, find.text('Eye exercises'));
    await tester.tap(find.text('Eye exercises'));
    await tester.pumpAndSettle();
    await tester.enterText(
      find.byKey(const ValueKey('ownReminder.name')),
      'Eye rest',
    );
    await tester.tap(find.byKey(const ValueKey('ownReminder.save')));
    await tester.settle();
    expect(backend.ownReminders.single['name'], 'Eye rest');
    expect(notifications.scheduled[9180]!.title, 'Eye rest');

    await tester.tap(find.text('Eye rest'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Remove reminder'));
    await tester.settle();
    expect(backend.ownReminders, isEmpty);
    expect(notifications.scheduled.containsKey(9180), isFalse);
  });

  testWidgets('quiet hours hold reminders, then one notification names them', (
    tester,
  ) async {
    final notifications = FakeNotificationGateway();
    final backend = FakeBackend()
      ..ownReminders.add(reminder('r1', 'Stretch', 6 * 60))
      ..quietHours.add({
        'id': 'q1',
        'days': everyDay,
        'startMinute': 22 * 60,
        'endMinute': 7 * 60 + 30,
      });
    await tester.pumpApp(notifications: notifications, backend: backend);
    await tester.skipSplash();

    // The morning briefing at 7:00 and Stretch at 6:00 are both held.
    expect(notifications.scheduled.containsKey(9101), isFalse);
    expect(notifications.scheduled.containsKey(9180), isFalse);
    final held = notifications.scheduled[9260]!;
    expect(held.title, 'Quiet hours are over');
    expect(held.body, 'While it was quiet: Morning briefing, Stretch.');
    expect((held.firstAt.hour, held.firstAt.minute), (7, 30));
    expect(held.weekly, isFalse);
    // The evening nudge isn't in quiet hours.
    expect(notifications.scheduled.containsKey(9102), isTrue);
  });

  testWidgets('quiet hours added in Settings are saved to the account', (
    tester,
  ) async {
    final backend = FakeBackend();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await openSettings(tester);

    await scrollTo(tester, find.byKey(const ValueKey('quiet.add')));
    await tester.tap(find.byKey(const ValueKey('quiet.add')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const ValueKey('quiet.save')));
    await tester.settle();

    final sent =
        backend.sentTo('PUT /api/v1/reminders/quiet-hours').single.body! as Map;
    expect(sent['periods'], [
      {'days': everyDay, 'startMinute': 22 * 60, 'endMinute': 7 * 60},
    ]);
    expect(find.text('10:00 PM to 7:00 AM'), findsOneWidget);
    expect(find.text('Every day · Ends the next day'), findsOneWidget);
  });

  testWidgets("a habit's reminder isn't sent on a day it's already ticked", (
    tester,
  ) async {
    final notifications = FakeNotificationGateway();
    final backend = FakeBackend()
      ..tieNames['g1'] = 'Stretch every day'
      ..doneToday.add('g1')
      ..ownReminders.add(
        reminder('r1', 'Stretch', 23 * 60 + 59, tie: 'HABIT', tieId: 'g1'),
      );
    await tester.pumpApp(notifications: notifications, backend: backend);
    await tester.skipSplash();

    final next = notifications.scheduled[9180]!.firstAt;
    final today = DateTime.now();
    expect(
      (next.year, next.month, next.day) == (today.year, today.month, today.day),
      isFalse,
    );
    expect(notifications.scheduled[9180]!.body, 'Tap to tick it off.');
  });

  testWidgets('tapping one tied to a habit offers to tick it', (tester) async {
    final notifications = FakeNotificationGateway();
    final backend = FakeBackend()
      ..prefixHandlers['PUT /api/v1/goals/'] = (_) =>
          ResponseBody.fromString('', 204);
    await tester.pumpApp(notifications: notifications, backend: backend);
    await tester.skipSplash();

    notifications.tap(
      routePayload(AppRoutes.logHabit('g1', 'Stretch every day')),
    );
    await tester.settle();

    expect(currentTab(tester), AppTab.log);
    expect(find.text('Stretch every day'), findsOneWidget);
    await tester.tap(find.text('Tick it off'));
    await tester.settle();

    expect(
      backend.requests.where(
        (r) => r.key.startsWith('PUT /api/v1/goals/g1/ticks/'),
      ),
      hasLength(1),
    );
    expect(find.text('Ticked Stretch every day for today.'), findsOneWidget);
  });

  testWidgets('tapping one tied to a session offers to start it', (
    tester,
  ) async {
    final notifications = FakeNotificationGateway();
    await tester.pumpApp(notifications: notifications);
    await tester.skipSplash();

    notifications.tap(routePayload(AppRoutes.trainStartSession('s1', 'Push')));
    await tester.settle();

    expect(currentTab(tester), AppTab.train);
    expect(find.text('Ready for Push?'), findsOneWidget);
    await tester.tap(find.text('Not now'));
    await tester.settle();
    expect(find.text('Ready for Push?'), findsNothing);
  });

  testWidgets('tied to nothing, it opens Today', (tester) async {
    final notifications = FakeNotificationGateway();
    await tester.pumpApp(notifications: notifications);
    await tester.skipSplash();
    notifications.tap('evening');
    await tester.settle();
    expect(currentTab(tester), AppTab.log);

    notifications.tap(routePayload(AppRoutes.today));
    await tester.settle();

    expect(currentTab(tester), AppTab.today);
  });
}
