import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/data/latest.dart' as tz_data;
import 'package:timezone/timezone.dart' as tz;
import 'package:wakelock_plus/wakelock_plus.dart';

import '../reminders/reminder_spec.dart';
import '../reminders/reminders.dart';
import 'rest_buzz.dart';
import 'session_notice.dart';

/// What the phone does around the rest timer (FR-TRN-10): the session's
/// notification, the strong vibration and sound when rest ends, and keeping
/// the screen awake during a session. Tests swap in a fake.
abstract class RestAlerts {
  /// Schedules "rest done" for when the phone is locked or the app is in the
  /// background, buzzing [buzz] (none when null). Replaces any earlier one.
  /// While the session's notification shows a rest, it changes to the rest's
  /// [SessionNotice.afterRest] instead of [title] and [body].
  Future<void> schedule(
    DateTime at, {
    required String title,
    required String body,
    required RestBuzz? buzz,
    required bool sound,
  });

  /// Cancels the scheduled "rest done". The session's notification stays.
  Future<void> cancel();

  /// Shows [notice] as the session's notification (D65), or takes it away
  /// when null. It's one notification all session, changed in place.
  Future<void> showSession(SessionNotice? notice);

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

  static AndroidNotificationDetails _details(
    RestBuzz? buzz,
    bool sound, [
    SessionNotice? then,
  ]) => AndroidNotificationDetails(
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
    vibrationPattern: buzz == null ? null : Int64List.fromList(buzz.timings),
    autoCancel: then == null,
    subText: then?.session,
    showWhen: then?.since != null,
    when: then?.since?.millisecondsSinceEpoch,
    usesChronometer: then?.since != null,
    actions: then == null ? null : _actions(then),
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
    await _plugin
        .resolvePlatformSpecificImplementation<
          IOSFlutterLocalNotificationsPlugin
        >()
        ?.requestPermissions(alert: true, sound: true);
    _ready = true;
  }

  /// Every call to the plugin, one after another, so a change made while
  /// another is on its way can't land first.
  Future<void> _queue = Future<void>.value();

  Future<void> _enqueue(Future<void> Function() work) {
    final done = _queue.then((_) => work()).catchError((Object _) {
      // Without notifications the timer still works with the app open.
    });
    _queue = done;
    return done;
  }

  /// The session's notification as last shown, kept to show again.
  SessionNotice? _session;

  /// The "rest done" scheduled, kept to change what it shows.
  ({DateTime at, String title, String body, RestBuzz? buzz, bool sound})?
  _alarm;

  /// The channel for the session's notification: silent, as it changes
  /// all session.
  static const _sessionChannel = 'training_session';

  @override
  Future<void> schedule(
    DateTime at, {
    required String title,
    required String body,
    required RestBuzz? buzz,
    required bool sound,
  }) => _enqueue(() async {
    _alarm = (at: at, title: title, body: body, buzz: buzz, sound: sound);
    await _init();
    await _scheduleAlarm();
  });

  Future<void> _scheduleAlarm() async {
    final alarm = _alarm;
    if (alarm == null) return;
    final android = _plugin
        .resolvePlatformSpecificImplementation<
          AndroidFlutterLocalNotificationsPlugin
        >();
    await _dropOtherChannels(android, _channelId(alarm.buzz, alarm.sound));
    final exact = await android?.canScheduleExactNotifications() ?? false;
    final then = _session?.afterRest;
    await _plugin.zonedSchedule(
      id: _id,
      title: then?.title ?? alarm.title,
      body: then?.body ?? alarm.body,
      scheduledDate: tz.TZDateTime.from(alarm.at, tz.UTC),
      notificationDetails: NotificationDetails(
        android: _details(alarm.buzz, alarm.sound, then),
        // Time-sensitive, so it gets through a Focus that allows it. iOS plays
        // its own vibration, not the pattern (FR-IOS-05).
        iOS: DarwinNotificationDetails(
          presentSound: alarm.sound,
          interruptionLevel: InterruptionLevel.timeSensitive,
        ),
      ),
      payload: _payload(then),
      androidScheduleMode: exact
          ? AndroidScheduleMode.exactAllowWhileIdle
          : AndroidScheduleMode.inexactAllowWhileIdle,
    );
  }

  @override
  Future<void> cancel() => _enqueue(() async {
    if (_alarm == null) return;
    _alarm = null;
    await _init();
    // This also takes away what's showing, so the session's goes back.
    await _plugin.cancel(id: _id);
    if (_session case final session?) await _show(session);
  });

  @override
  Future<void> showSession(SessionNotice? notice) => _enqueue(() async {
    final before = _session;
    _session = notice;
    await _init();
    if (notice == null) {
      _alarm = null;
      await _plugin.cancel(id: _id);
      return;
    }
    final alarm = _alarm;
    // Once the rest is over, "rest done" shows the set up next already, and
    // showing it again would stop its buzz.
    if (alarm != null &&
        !DateTime.now().isBefore(alarm.at) &&
        notice == before?.afterRest) {
      return;
    }
    await _show(notice);
    if (alarm != null &&
        notice.afterRest != before?.afterRest &&
        DateTime.now().isBefore(alarm.at)) {
      await _scheduleAlarm();
    }
  });

  Future<void> _show(SessionNotice notice) => _plugin.show(
    id: _id,
    title: notice.title,
    body: notice.body,
    notificationDetails: NotificationDetails(
      android: _sessionDetails(notice),
      // The session's own notice stays quiet on iPhone.
      iOS: const DarwinNotificationDetails(
        presentSound: false,
        interruptionLevel: InterruptionLevel.passive,
      ),
    ),
    payload: _payload(notice),
  );

  /// Opens the session, from a tap on its notification.
  static String? _payload(SessionNotice? notice) =>
      notice?.route == null ? null : routePayload(notice!.route!);

  static List<AndroidNotificationAction> _actions(SessionNotice notice) => [
    for (final button in notice.buttons)
      AndroidNotificationAction(
        button.id,
        button.label,
        // Open opens the app; the others work from the lock screen and a
        // watch without it.
        showsUserInterface: button.id == SessionAction.open.id,
        cancelNotification: false,
      ),
  ];

  /// The session's notification: silent, and not marked ongoing, as a watch
  /// only shows the phone's notifications that aren't.
  static AndroidNotificationDetails _sessionDetails(SessionNotice notice) {
    final at = notice.restEnds ?? notice.since;
    return AndroidNotificationDetails(
      _sessionChannel,
      'Training session',
      channelDescription: 'The session under way, with its rest timer',
      importance: Importance.low,
      priority: Priority.low,
      icon: 'ic_notification',
      category: AndroidNotificationCategory.workout,
      visibility: NotificationVisibility.public,
      playSound: false,
      enableVibration: false,
      onlyAlertOnce: true,
      autoCancel: false,
      subText: notice.session,
      showWhen: at != null,
      when: at?.millisecondsSinceEpoch,
      usesChronometer: at != null,
      chronometerCountDown: notice.resting,
      showProgress: notice.resting && (notice.restTotal ?? 0) > 0,
      maxProgress: notice.restTotal ?? 0,
      progress: notice.restLeft ?? 0,
      actions: _actions(notice),
    );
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
    // In the background, "rest done" buzzes and shows the next set.
    final open =
        WidgetsBinding.instance.lifecycleState == AppLifecycleState.resumed;
    if (!open) return;
    var buzzed = false;
    await _enqueue(() async {
      // "Rest done" may have gone off a moment before the app's own timer.
      buzzed = await _alarmShowing();
      if (_alarm == null) return;
      _alarm = null;
      await _plugin.cancel(id: _id);
      if (_session case final session?) await _show(session);
    });
    if (buzzed) return;
    if (buzz != null) await _buzz(buzz);
    if (sound) await SystemSound.play(SystemSoundType.alert);
  }

  Future<bool> _alarmShowing() async {
    try {
      await _init();
      final android = _plugin
          .resolvePlatformSpecificImplementation<
            AndroidFlutterLocalNotificationsPlugin
          >();
      final active = await android?.getActiveNotifications() ?? const [];
      return active.any(
        (n) =>
            n.id == _id && (n.channelId?.startsWith(_channelPrefix) ?? false),
      );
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
