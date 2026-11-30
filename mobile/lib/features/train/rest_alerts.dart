import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/data/latest.dart' as tz_data;
import 'package:timezone/timezone.dart' as tz;
import 'package:wakelock_plus/wakelock_plus.dart';

import '../reminders/reminders.dart';
import 'rest_buzz.dart';

/// What the phone does around the rest timer (FR-TRN-10): the lock-screen
/// notification, the strong vibration and sound when rest ends, and keeping
/// the screen awake during a session. Tests swap in a fake.
abstract class RestAlerts {
  /// Schedules "rest done" for when the phone is locked or the app is in the
  /// background, buzzing [buzz] (none when null). Replaces any earlier one.
  Future<void> schedule(
    DateTime at, {
    required String title,
    required String body,
    required RestBuzz? buzz,
    required bool sound,
  });

  Future<void> cancel();

  /// The rest is over. With the app open, buzz [buzz] (none when null) and
  /// sound if wanted, unless the notification already did. With the app in
  /// the background, the scheduled notification does both, so this leaves it.
  Future<void> finished({required bool sound, required RestBuzz? buzz});

  /// Plays [buzz] once, for choosing one in Settings.
  Future<void> preview(RestBuzz buzz);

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

  /// Plays a vibration pattern with alarm strength (MainActivity.kt).
  static const _vibrator = MethodChannel('app.relentless/vibrate');

  /// Android fixes a channel's vibration and sound when it's made, so each
  /// choice gets its own channel, and the ones not in use are deleted so
  /// Android's settings show just one "Rest timer".
  static const _channelPrefix = 'rest_timer';

  static String _channelId(RestBuzz? buzz, bool sound) =>
      '${_channelPrefix}_${buzz?.name ?? 'still'}_${sound ? 'sound' : 'quiet'}';

  static AndroidNotificationDetails _details(RestBuzz? buzz, bool sound) =>
      AndroidNotificationDetails(
        _channelId(buzz, sound),
        'Rest timer',
        channelDescription: 'Tells you when your rest between sets is over',
        importance: Importance.high,
        priority: Priority.high,
        icon: 'ic_notification',
        category: AndroidNotificationCategory.alarm,
        visibility: NotificationVisibility.public,
        playSound: sound,
        enableVibration: buzz != null,
        vibrationPattern: buzz == null
            ? null
            : Int64List.fromList(buzz.timings),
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
    required RestBuzz? buzz,
    required bool sound,
  }) async {
    try {
      await _init();
      final android = _plugin
          .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin
          >();
      await _dropOtherChannels(android, _channelId(buzz, sound));
      final exact = await android?.canScheduleExactNotifications() ?? false;
      await _plugin.zonedSchedule(
        id: _id,
        title: title,
        body: body,
        scheduledDate: tz.TZDateTime.from(at, tz.UTC),
        notificationDetails: NotificationDetails(
          android: _details(buzz, sound),
        ),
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

  Future<void> _dropOtherChannels(
    AndroidFlutterLocalNotificationsPlugin? android,
    String keep,
  ) async {
    if (android == null) return;
    final channels = await android.getNotificationChannels() ?? const [];
    for (final channel in channels) {
      if (channel.id.startsWith(_channelPrefix) && channel.id != keep) {
        await android.deleteNotificationChannel(channelId: channel.id);
      }
    }
  }

  @override
  Future<void> finished({required bool sound, required RestBuzz? buzz}) async {
    // In the background, the notification buzzes and shows the next set.
    final open =
        WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed;
    if (!open) return;
    // The notification may have gone off a moment before the app's own timer.
    if (await _notificationShowing()) {
      await cancel();
      return;
    }
    await cancel();
    if (buzz != null) await _buzz(buzz);
    if (sound) await SystemSound.play(SystemSoundType.alert);
  }

  Future<bool> _notificationShowing() async {
    try {
      await _init();
      final android = _plugin
          .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin
          >();
      final active = await android?.getActiveNotifications() ?? const [];
      return active.any((n) => n.id == _id);
    } on Object {
      return false;
    }
  }

  @override
  Future<void> preview(RestBuzz buzz) => _buzz(buzz);

  Future<void> _buzz(RestBuzz buzz) async {
    try {
      final played = await _vibrator.invokeMethod<bool>('buzz', {
        'timings': buzz.timings,
      });
      if (played ?? false) return;
    } on Object {
      // Fall back to the haptic engine below.
    }
    await HapticFeedback.heavyImpact();
    await Future<void>.delayed(const Duration(milliseconds: 120));
    await HapticFeedback.heavyImpact();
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
