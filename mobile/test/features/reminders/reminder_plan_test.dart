import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/reminders/reminder_plan.dart';
import 'package:relentless/features/reminders/reminder_spec.dart';

/// Quiet hours and reminders on some days of the week (FR-NOT-03, FR-NOT-04).
void main() {
  ReminderSpec builtIn(ReminderKind kind, int minute) => ReminderSpec(
    kind: kind,
    minuteOfDay: minute,
    title: kind.name,
    body: '',
    channelName: '${kind.name} channel',
    showOnLockScreen: false,
  );

  ReminderSpec own(
    int slot,
    String name,
    int minute, {
    Set<int> days = const {},
    bool skipToday = false,
  }) => ReminderSpec(
    kind: ReminderKind.custom,
    slot: slot,
    minuteOfDay: minute,
    days: days,
    title: name,
    body: '',
    channelName: 'Your reminders',
    showOnLockScreen: false,
    route: '/today',
    label: name,
    skipToday: skipToday,
  );

  const held = (
    title: 'Quiet hours are over',
    body: _list,
    channelName: 'Held in quiet hours',
  );

  const weekdays = {1, 2, 3, 4, 5};
  const everyDay = {1, 2, 3, 4, 5, 6, 7};

  List<(int, int?, int, String)> shape(List<PlannedReminder> planned) => [
    for (final p in planned) (p.id, p.weekday, p.minuteOfDay, p.title),
  ];

  test('every day with no quiet hours: one daily notification, its old id', () {
    expect(shape(planReminders([builtIn(ReminderKind.morning, 420)])), [
      (9101, null, 420, 'morning'),
    ]);
  });

  test('your own on some days: one a week on each, in its block of ids', () {
    expect(
      shape(
        planReminders([
          own(0, 'Eyes', 1080, days: {1, 3, 5}),
        ]),
      ),
      [
        (9181, 1, 1080, 'Eyes'),
        (9183, 3, 1080, 'Eyes'),
        (9185, 5, 1080, 'Eyes'),
      ],
    );
    expect(shape(planReminders([own(2, 'Read', 1200)])), [
      (9196, null, 1200, 'Read'),
    ]);
  });

  test('one held overnight comes as itself when quiet hours end', () {
    final quiet = QuietWeek([
      const QuietSpan(days: everyDay, startMinute: 22 * 60, endMinute: 450),
    ]);
    expect(
      shape(
        planReminders(
          [
            builtIn(ReminderKind.morning, 420),
            builtIn(ReminderKind.evening, 1230),
          ],
          quiet: quiet,
          held: held,
        ),
      ),
      [(9102, null, 1230, 'evening'), (9260, null, 450, 'morning')],
    );
  });

  test('several held come as one notification naming each', () {
    final quiet = QuietWeek([
      const QuietSpan(days: everyDay, startMinute: 22 * 60, endMinute: 450),
    ]);
    final planned = planReminders(
      [builtIn(ReminderKind.morning, 420), own(0, 'Stretch', 360)],
      quiet: quiet,
      held: held,
    );
    expect(planned, hasLength(1));
    expect(planned.single.id, 9260);
    expect(planned.single.weekday, isNull);
    expect(planned.single.minuteOfDay, 450);
    expect(planned.single.title, 'Quiet hours are over');
    expect(planned.single.body, 'morning channel, Stretch');
    expect(planned.single.channelId, 'reminders.held');
    // It opens Today.
    expect(reminderRoute(planned.single.payload), '/today');
  });

  test('work hours on weekdays hold it then; at the weekend it comes', () {
    final quiet = QuietWeek([
      const QuietSpan(days: weekdays, startMinute: 9 * 60, endMinute: 17 * 60),
    ]);
    expect(shape(planReminders([own(0, 'Water', 12 * 60)], quiet: quiet)), [
      (9186, 6, 720, 'Water'),
      (9187, 7, 720, 'Water'),
      (9261, 1, 1020, 'Water'),
      (9262, 2, 1020, 'Water'),
      (9263, 3, 1020, 'Water'),
      (9264, 4, 1020, 'Water'),
      (9265, 5, 1020, 'Water'),
    ]);
  });

  test('overlapping quiet periods hold it until the last one ends', () {
    final quiet = QuietWeek([
      const QuietSpan(days: {2}, startMinute: 9 * 60, endMinute: 12 * 60),
      const QuietSpan(days: {2}, startMinute: 11 * 60, endMinute: 14 * 60),
    ]);
    expect(quiet.heldUntil(minuteOfWeek(2, 10 * 60)), minuteOfWeek(2, 840));
    expect(quiet.heldUntil(minuteOfWeek(2, 14 * 60)), isNull);
    expect(quiet.heldUntil(minuteOfWeek(2, 8 * 60 + 59)), isNull);
  });

  test("Sunday night's quiet runs into Monday morning", () {
    final quiet = QuietWeek([
      const QuietSpan(days: {7}, startMinute: 22 * 60, endMinute: 7 * 60),
      const QuietSpan(days: {1}, startMinute: 0, endMinute: 60),
    ]);
    expect(quiet.heldUntil(minuteOfWeek(1, 6 * 60)), minuteOfWeek(1, 420));
    expect(quiet.heldUntil(minuteOfWeek(7, 23 * 60)), minuteOfWeek(1, 420));
    expect(quiet.heldUntil(minuteOfWeek(1, 8 * 60)), isNull);
    expect(quiet.heldUntil(minuteOfWeek(7, 21 * 60)), isNull);
  });

  test('quiet all week round: nothing arrives', () {
    final quiet = QuietWeek([
      const QuietSpan(days: everyDay, startMinute: 0, endMinute: 720),
      const QuietSpan(days: everyDay, startMinute: 720, endMinute: 0),
    ]);
    expect(quiet.always, isTrue);
    expect(
      planReminders([builtIn(ReminderKind.morning, 420)], quiet: quiet),
      isEmpty,
    );
  });

  test('done today skips today, and so does what quiet hours held of it', () {
    final quiet = QuietWeek([
      const QuietSpan(days: everyDay, startMinute: 0, endMinute: 480),
    ]);
    final planned = planReminders([
      own(0, 'Stretch', 420, skipToday: true),
    ], quiet: quiet);
    expect(planned.single.skipToday, isTrue);
    expect(planned.single.minuteOfDay, 480);
  });

  test('a one-off is planned as it is, for the scheduler to move', () {
    final once = ReminderSpec(
      kind: ReminderKind.unlogged,
      minuteOfDay: 720,
      title: 'Fill in',
      body: '',
      channelName: 'Days',
      showOnLockScreen: false,
      repeats: false,
    );
    final quiet = QuietWeek([
      const QuietSpan(days: everyDay, startMinute: 660, endMinute: 780),
    ]);
    expect(shape(planReminders([once], quiet: quiet)), [
      (9104, null, 720, 'Fill in'),
    ]);
  });

  test('payloads: a built-in names its kind, your own its screen', () {
    expect(reminderRoute('morning'), '/coach');
    expect(reminderRoute(routePayload('/log?start=habit')), '/log?start=habit');
    expect(reminderRoute('route:nowhere'), isNull);
    expect(reminderRoute('something else'), isNull);
  });
}

String _list(List<String> labels) => labels.join(', ');
