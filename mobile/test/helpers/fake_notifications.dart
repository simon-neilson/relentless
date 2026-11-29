import 'package:relentless/features/reminders/notification_gateway.dart';

/// Android's notifications, answered by the test.
class FakeNotificationGateway implements NotificationGateway {
  FakeNotificationGateway({
    this.allowed = true,
    this.exactAllowed = true,
    this.grantsWhenAsked = true,
    this.launchedBy,
  });

  /// Whether the app may show notifications.
  bool allowed;

  /// Whether Android lets the app set exact alarms.
  bool exactAllowed;

  /// Whether the user says yes to the notification prompt.
  bool grantsWhenAsked;

  /// The payload of the reminder that started the app, if one did.
  String? launchedBy;

  /// Makes scheduling an exact reminder fail, as if the permission went
  /// between the check and the call.
  bool refusesExact = false;

  /// What is scheduled now, by id.
  final scheduled = <int, ScheduledReminder>{};

  /// Every schedule and cancel, in order: `schedule 9101`, `cancel 9102`.
  final calls = <String>[];

  int notificationPrompts = 0;
  int exactAlarmScreens = 0;
  int settingsScreens = 0;

  void Function(String? payload)? _onOpened;

  /// As if the user tapped the reminder with [payload] while the app is open.
  void tap(String payload) => _onOpened!(payload);

  @override
  Future<void> initialize({
    required void Function(String? payload) onOpened,
  }) async {
    _onOpened = onOpened;
  }

  @override
  Future<String?> launchPayload() async => launchedBy;

  @override
  Future<bool> notificationsAllowed() async => allowed;

  @override
  Future<bool> requestNotifications() async {
    notificationPrompts++;
    if (grantsWhenAsked) allowed = true;
    return allowed;
  }

  @override
  Future<bool> exactAlarmsAllowed() async => exactAllowed;

  @override
  Future<void> requestExactAlarms() async {
    exactAlarmScreens++;
  }

  @override
  Future<void> openNotificationSettings() async {
    settingsScreens++;
  }

  @override
  Future<void> schedule(ScheduledReminder reminder) async {
    if (reminder.exact && (refusesExact || !exactAllowed)) {
      throw const ExactAlarmsNotAllowed();
    }
    calls.add('schedule ${reminder.id}');
    scheduled[reminder.id] = reminder;
  }

  @override
  Future<void> cancel(int id) async {
    calls.add('cancel $id');
    scheduled.remove(id);
  }
}
