import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_local_notifications/flutter_local_notifications.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:timezone/timezone.dart' as tz;

import '../train/session_notice.dart';
import 'notification_actions.dart';

/// A reminder ready for Android: [ReminderSpec]'s text, with the instant of its
/// first showing worked out in the phone's timezone.
@immutable
class ScheduledReminder {
  const ScheduledReminder({
    required this.id,
    required this.channelId,
    required this.channelName,
    required this.title,
    required this.body,
    required this.payload,
    required this.firstAt,
    required this.exact,
    required this.showOnLockScreen,
    this.repeats = true,
    this.weekly = false,
  });

  final int id;
  final String channelId;
  final String channelName;
  final String title;
  final String body;

  /// Handed back when the reminder is tapped.
  final String payload;

  /// The first showing. If it [repeats], it comes back every day at the same
  /// time on the clock in [firstAt]'s timezone.
  final tz.TZDateTime firstAt;

  final bool repeats;

  /// If it [repeats], once a week on [firstAt]'s day rather than every day.
  final bool weekly;

  /// At the minute, or roughly then if Android won't allow exact alarms.
  final bool exact;

  final bool showOnLockScreen;
}

/// What the reminders need from Android's notifications, behind an interface so
/// tests can stand in for it.
abstract interface class NotificationGateway {
  /// Must finish before anything else is called. [onOpened] gets the payload
  /// of a reminder tapped while the app is running.
  Future<void> initialize({required void Function(String? payload) onOpened});

  /// The payload of the reminder that started the app, if one did.
  Future<String?> launchPayload();

  /// Whether Android will show this app's notifications at all.
  Future<bool> notificationsAllowed();

  /// Asks for the notification permission (Android 13 and later). Android
  /// shows its prompt at most twice; after that this just answers false.
  Future<bool> requestNotifications();

  /// Whether Android lets this app set exact alarms. From Android 14 that's
  /// off until the user allows "Alarms & reminders" for the app.
  Future<bool> exactAlarmsAllowed();

  /// Opens Android's "Alarms & reminders" screen for the app.
  Future<void> requestExactAlarms();

  /// Opens Android's notification settings for the app.
  Future<void> openNotificationSettings();

  /// Schedules [reminder], replacing any with the same id. Throws
  /// [ExactAlarmsNotAllowed] if it's exact and Android refuses.
  Future<void> schedule(ScheduledReminder reminder);

  Future<void> cancel(int id);
}

class ExactAlarmsNotAllowed implements Exception {
  const ExactAlarmsNotAllowed();
}

final notificationGatewayProvider = Provider<NotificationGateway>(
  (ref) => LocalNotificationGateway(),
);

/// The real thing, on the flutter_local_notifications plugin. Nothing leaves
/// the phone: there is no push service (FR-NOT-01).
class LocalNotificationGateway implements NotificationGateway {
  LocalNotificationGateway([FlutterLocalNotificationsPlugin? plugin])
    : _plugin = plugin ?? FlutterLocalNotificationsPlugin();

  /// res/drawable/ic_notification.xml.
  static const _icon = 'ic_notification';

  final FlutterLocalNotificationsPlugin _plugin;

  AndroidFlutterLocalNotificationsPlugin? get _android => _plugin
      .resolvePlatformSpecificImplementation<
        AndroidFlutterLocalNotificationsPlugin
      >();

  IOSFlutterLocalNotificationsPlugin? get _ios => _plugin
      .resolvePlatformSpecificImplementation<
        IOSFlutterLocalNotificationsPlugin
      >();

  @override
  Future<void> initialize({
    required void Function(String? payload) onOpened,
  }) async {
    await _plugin.initialize(
      settings: const InitializationSettings(
        android: AndroidInitializationSettings(_icon),
        // iOS asks when the first reminder or rest alert is switched on, not
        // at launch (FR-IOS-05).
        iOS: DarwinInitializationSettings(
          requestAlertPermission: false,
          requestBadgePermission: false,
          requestSoundPermission: false,
        ),
      ),
      // The session's buttons that don't open the app (FR-TRN-10).
      onDidReceiveBackgroundNotificationResponse:
          notificationActionInBackground,
      onDidReceiveNotificationResponse: (response) {
        if (response.actionId case final action?) {
          notificationActions.add(action);
        } else {
          onOpened(response.payload);
        }
      },
    );
  }

  @override
  Future<String?> launchPayload() async {
    final details = await _plugin.getNotificationAppLaunchDetails();
    if (details == null || !details.didNotificationLaunchApp) return null;
    return details.notificationResponse?.payload;
  }

  @override
  Future<bool> notificationsAllowed() async =>
      await _android?.areNotificationsEnabled() ??
      (await _ios?.checkPermissions())?.isEnabled ??
      false;

  @override
  Future<bool> requestNotifications() async =>
      await _android?.requestNotificationsPermission() ??
      await _ios?.requestPermissions(alert: true, sound: true) ??
      false;

  /// iOS has no such permission: its alarms are always on time.
  @override
  Future<bool> exactAlarmsAllowed() async =>
      await _android?.canScheduleExactNotifications() ?? _ios != null;

  @override
  Future<void> requestExactAlarms() async {
    await _android?.requestExactAlarmsPermission();
  }

  @override
  Future<void> openNotificationSettings() async {
    await _plugin.openAppNotificationSettings();
  }

  @override
  Future<void> schedule(ScheduledReminder reminder) async {
    try {
      await _plugin.zonedSchedule(
        id: reminder.id,
        title: reminder.title,
        body: reminder.body,
        payload: reminder.payload,
        scheduledDate: reminder.firstAt,
        // Every day, or every week on that day, at the same time on the
        // clock, across daylight saving.
        matchDateTimeComponents: !reminder.repeats
            ? null
            : reminder.weekly
            ? DateTimeComponents.dayOfWeekAndTime
            : DateTimeComponents.time,
        androidScheduleMode: reminder.exact
            ? AndroidScheduleMode.exactAllowWhileIdle
            : AndroidScheduleMode.inexactAllowWhileIdle,
        notificationDetails: NotificationDetails(
          android: AndroidNotificationDetails(
            reminder.channelId,
            reminder.channelName,
            category: AndroidNotificationCategory.reminder,
            // Private: on a locked screen Android shows that Relentless has a
            // notification, without its text (FR-NOT-02).
            visibility: reminder.showOnLockScreen
                ? NotificationVisibility.public
                : NotificationVisibility.private,
          ),
        ),
      );
    } on PlatformException catch (error) {
      if (error.code == 'exact_alarms_not_permitted') {
        throw const ExactAlarmsNotAllowed();
      }
      rethrow;
    }
  }

  @override
  Future<void> cancel(int id) => _plugin.cancel(id: id);
}
