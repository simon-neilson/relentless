import 'package:flutter/services.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/data/latest.dart' as tz_data;
import 'package:timezone/timezone.dart' as tz;
import 'package:wakelock_plus/wakelock_plus.dart';

import '../reminders/reminders.dart';

/// What the phone does around the rest timer (FR-TRN-10): the lock-screen
/// notification, the strong vibration and sound when rest ends, and keeping
/// the screen awake during a session. Tests swap in a fake.
abstract class RestAlerts {
  /// Schedules "rest done" for when the phone is locked or the app is in the
  /// background. Replaces any earlier one.
  Future<void> schedule(
    DateTime at, {
    required String title,
    required String body,
  });

  Future<void> cancel();

  /// The rest is over, with the app open: vibrate hard, and sound if wanted.
  Future<void> finished({required bool sound});

  /// A light tick for saving a set (DESIGN.md §4).
  Future<void> tick();

  Future<void> keepAwake(bool on);
}

final restAlertsProvider = Provider<RestAlerts>(
  (ref) => PlatformRestAlerts(ready: () => ref.read(remindersProvider).ready),
);

/// [RestAlerts] on the phone, with flutter_local_notifications.
///
/// Reminders (M9) set the plugin up, with the handler for tapping a
/// notification; this waits for that rather than setting it up again, which
/// would replace the handler.
class PlatformRestAlerts implements RestAlerts {
  PlatformRestAlerts({required this.ready});

  /// Completes when reminders have set the notifications plugin up.
  final Future<void> Function() ready;

  static const _id = 7001;
  static const _channel = AndroidNotificationDetails(
    'rest_timer',
    'Rest timer',
    channelDescription: 'Tells you when your rest between sets is over',
    importance: Importance.high,
    priority: Priority.high,
    icon: 'ic_notification',
    category: AndroidNotificationCategory.alarm,
    visibility: NotificationVisibility.public,
  );

  final _plugin = FlutterLocalNotificationsPlugin();
  bool _ready = false;

  Future<void> _init() async {
    if (_ready) return;
    tz_data.initializeTimeZones();
    await ready();
    final android = _plugin
        .resolvePlatformSpecificImplementation<
          AndroidFlutterLocalNotificationsPlugin
        >();
    await android?.requestNotificationsPermission();
    _ready = true;
  }

  @override
  Future<void> schedule(
    DateTime at, {
    required String title,
    required String body,
  }) async {
    try {
      await _init();
      final android = _plugin
          .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin
          >();
      final exact = await android?.canScheduleExactNotifications() ?? false;
      await _plugin.zonedSchedule(
        id: _id,
        title: title,
        body: body,
        scheduledDate: tz.TZDateTime.from(at, tz.UTC),
        notificationDetails: const NotificationDetails(android: _channel),
        androidScheduleMode: exact
            ? AndroidScheduleMode.exactAllowWhileIdle
            : AndroidScheduleMode.inexactAllowWhileIdle,
      );
    } on Object {
      // Without notifications the timer still works with the app open.
    }
  }

  @override
  Future<void> cancel() async {
    try {
      await _init();
      await _plugin.cancel(id: _id);
    } on Object {
      // Nothing was scheduled.
    }
  }

  @override
  Future<void> finished({required bool sound}) async {
    await HapticFeedback.heavyImpact();
    await Future<void>.delayed(const Duration(milliseconds: 120));
    await HapticFeedback.heavyImpact();
    if (sound) await SystemSound.play(SystemSoundType.alert);
  }

  @override
  Future<void> tick() => HapticFeedback.lightImpact();

  @override
  Future<void> keepAwake(bool on) async {
    try {
      await WakelockPlus.toggle(enable: on);
    } on Object {
      // Not every device allows it.
    }
  }
}
