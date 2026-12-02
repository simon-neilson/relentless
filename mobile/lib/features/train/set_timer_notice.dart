import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/data/latest.dart' as tz_data;
import 'package:timezone/timezone.dart' as tz;

import '../reminders/notification_actions.dart';
import '../reminders/reminders.dart';

/// A button on the set timer's notification.
enum SetTimerAction {
  pause('set_timer_pause'),
  resume('set_timer_resume'),
  finish('set_timer_finish');

  const SetTimerAction(this.id);

  /// The notification's id for the button.
  final String id;

  static SetTimerAction? fromId(String id) {
    for (final action in values) {
      if (action.id == id) return action;
    }
    return null;
  }
}

/// The words on the set timer's notification, from the strings file.
typedef SetTimerWords = ({
  String title,
  String body,
  String pause,
  String resume,
  String finish,
  String timeUp,
});

/// A timed set's timer in the notification bar, with pause and finish, so it
/// can be followed and stopped with the app closed (FR-TRN-42). Tests swap
/// in a fake.
abstract class SetTimerNotice {
  /// Shows the timer: counting from [since] while it runs, or stopped at
  /// [seconds]. With a [target], it counts down to it, and an alert comes
  /// when it's reached.
  Future<void> show({
    required SetTimerWords words,
    required int seconds,
    required DateTime? since,
    int? target,
  });

  /// Takes it away, with any alert still to come.
  Future<void> clear();

  /// The buttons pressed on it.
  Stream<SetTimerAction> get actions;
}

final setTimerNoticeProvider = Provider<SetTimerNotice>(
  (ref) =>
      PlatformSetTimerNotice(ready: () => ref.read(remindersProvider).ready),
);

/// [SetTimerNotice] on the phone, with flutter_local_notifications, after
/// reminders have set the plugin up.
class PlatformSetTimerNotice implements SetTimerNotice {
  PlatformSetTimerNotice({required this.ready});

  final Future<void> Function() ready;

  static const _timerId = 7090;
  static const _timeUpId = 7091;

  final _plugin = FlutterLocalNotificationsPlugin();
  bool _ready = false;

  Future<void> _init() async {
    if (_ready) return;
    tz_data.initializeTimeZones();
    await ready();
    _ready = true;
  }

  @override
  Stream<SetTimerAction> get actions => notificationActions.stream
      .map(SetTimerAction.fromId)
      .where((a) => a != null)
      .cast<SetTimerAction>();

  @override
  Future<void> show({
    required SetTimerWords words,
    required int seconds,
    required DateTime? since,
    int? target,
  }) async {
    try {
      await _init();
      final running = since != null;
      final now = DateTime.now();
      // Android's chronometer counts from "when": the start for a timer
      // counting up, the end for one counting down.
      final started = now.subtract(Duration(seconds: seconds));
      final ends = target == null
          ? null
          : now.add(Duration(seconds: target - seconds));
      final countDown = ends != null && ends.isAfter(now);
      await _plugin.show(
        id: _timerId,
        title: words.title,
        body: words.body,
        notificationDetails: NotificationDetails(
          android: AndroidNotificationDetails(
            'session_timer',
            'Session timer',
            channelDescription: 'A timed set while it runs',
            importance: Importance.low,
            priority: Priority.low,
            icon: 'ic_notification',
            ongoing: true,
            autoCancel: false,
            onlyAlertOnce: true,
            playSound: false,
            enableVibration: false,
            category: AndroidNotificationCategory.stopwatch,
            showWhen: running,
            when: !running
                ? null
                : (countDown ? ends : started).millisecondsSinceEpoch,
            usesChronometer: running,
            chronometerCountDown: running && countDown,
            actions: [
              AndroidNotificationAction(
                running ? SetTimerAction.pause.id : SetTimerAction.resume.id,
                running ? words.pause : words.resume,
                showsUserInterface: true,
                cancelNotification: false,
              ),
              AndroidNotificationAction(
                SetTimerAction.finish.id,
                words.finish,
                showsUserInterface: true,
              ),
            ],
          ),
        ),
      );
      await _plugin.cancel(id: _timeUpId);
      if (running && countDown) {
        final android = _plugin
            .resolvePlatformSpecificImplementation<
              AndroidFlutterLocalNotificationsPlugin
            >();
        final exact = await android?.canScheduleExactNotifications() ?? false;
        await _plugin.zonedSchedule(
          id: _timeUpId,
          title: words.title,
          body: words.timeUp,
          scheduledDate: tz.TZDateTime.from(ends, tz.UTC),
          notificationDetails: const NotificationDetails(
            android: AndroidNotificationDetails(
              'session_timer_done',
              'Timed set done',
              channelDescription: 'When a timed set reaches its time',
              importance: Importance.high,
              priority: Priority.high,
              icon: 'ic_notification',
            ),
          ),
          androidScheduleMode: exact
              ? AndroidScheduleMode.exactAllowWhileIdle
              : AndroidScheduleMode.inexactAllowWhileIdle,
        );
      }
    } on Object {
      // Without notifications the timer still runs in the app.
    }
  }

  @override
  Future<void> clear() async {
    try {
      await _init();
      await _plugin.cancel(id: _timerId);
      await _plugin.cancel(id: _timeUpId);
    } on Object {
      // Nothing was showing.
    }
  }
}
