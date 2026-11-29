import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../../core/device_timezone.dart';
import 'notification_gateway.dart';
import 'reminder_spec.dart';

final reminderSchedulerProvider = Provider<ReminderScheduler>(
  (ref) => ReminderScheduler(
    gateway: ref.watch(notificationGatewayProvider),
    store: ref.watch(deviceStoreProvider),
    // Asked fresh every time: the phone may have moved.
    timezone: () => ref.refresh(deviceTimezoneProvider.future),
    clock: ref.watch(clockProvider),
  ),
);

/// Puts [ReminderSpec]s on Android's alarm clock, and keeps them right as the
/// phone's timezone and permissions change (FR-NOT-01).
///
/// Android holds an alarm as an instant, and the notifications plugin repeats
/// it in the timezone it was scheduled in. So 7:00 am set in Sydney keeps
/// arriving at 7:00 am Sydney time after a flight to Perth, until it's
/// scheduled again. The specs are kept on the phone for that: [reschedule]
/// needs neither the API nor the app's screens.
///
/// After a restart the plugin's own boot receiver puts the alarms back.
class ReminderScheduler {
  ReminderScheduler({
    required this.gateway,
    required this.store,
    required this.timezone,
    required this.clock,
  });

  final NotificationGateway gateway;
  final SharedPreferencesWithCache store;

  /// The phone's IANA timezone, right now.
  final Future<String> Function() timezone;
  final DateTime Function() clock;

  static bool _zonesLoaded = false;

  /// Schedules exactly [specs], cancelling any other reminder.
  Future<void> apply(List<ReminderSpec> specs) async {
    final previous = _stored();
    final timezone = await this.timezone();
    final location = _location(timezone);
    final now = tz.TZDateTime.from(clock(), location);

    for (final id in previous.ids.difference({for (final s in specs) s.id})) {
      await gateway.cancel(id);
    }
    var exact = specs.isNotEmpty && await gateway.exactAlarmsAllowed();
    for (final spec in specs) {
      try {
        await gateway.schedule(_scheduled(spec, now, exact: exact));
      } on ExactAlarmsNotAllowed {
        // The permission went between the check and here.
        exact = false;
        await gateway.schedule(_scheduled(spec, now, exact: false));
      }
    }
    await store.setString(
      DeviceKeys.reminderPlan,
      jsonEncode(
        _StoredPlan(specs: specs, timezone: timezone, exact: exact).toJson(),
      ),
    );
  }

  /// What was scheduled last, as stored on the phone.
  List<ReminderSpec> get storedSpecs => _stored().specs;

  /// Schedules the stored reminders again. One that shows just once is left
  /// out: it may have shown already, and the app works it out afresh when
  /// it's next opened.
  Future<void> reschedule() => apply(_repeating(_stored().specs));

  /// Schedules the stored reminders again if the phone's timezone has changed
  /// since they were scheduled, or whether exact alarms are allowed has.
  /// Returns whether it did.
  Future<bool> rescheduleIfStale() async {
    final stored = _stored();
    if (stored.specs.isEmpty) return false;
    final timezone = await this.timezone();
    final exact = await gateway.exactAlarmsAllowed();
    if (timezone == stored.timezone && exact == stored.exact) return false;
    await apply(_repeating(stored.specs));
    return true;
  }

  static List<ReminderSpec> _repeating(List<ReminderSpec> specs) => [
    for (final spec in specs)
      if (spec.repeats) spec,
  ];

  /// Cancels every reminder and forgets them. For signing out.
  Future<void> clear() => apply(const []);

  /// The first time on or after [now] that the clock in [now]'s timezone
  /// reads [minuteOfDay].
  static tz.TZDateTime nextAt(int minuteOfDay, tz.TZDateTime now) {
    tz.TZDateTime on(int day) => tz.TZDateTime(
      now.location,
      now.year,
      now.month,
      day,
      minuteOfDay ~/ 60,
      minuteOfDay % 60,
    );
    final today = on(now.day);
    // Tomorrow by the calendar, not 24 hours on: the clocks may change.
    return today.isAfter(now) ? today : on(now.day + 1);
  }

  ScheduledReminder _scheduled(
    ReminderSpec spec,
    tz.TZDateTime now, {
    required bool exact,
  }) {
    var firstAt = nextAt(spec.minuteOfDay, now);
    if (spec.skipToday && firstAt.day == now.day) {
      firstAt = nextAt(spec.minuteOfDay, firstAt);
    }
    return ScheduledReminder(
      id: spec.id,
      channelId: 'reminders.${spec.kind.name}',
      channelName: spec.channelName,
      title: spec.title,
      body: spec.body,
      payload: spec.kind.name,
      // Android needs a timezone it knows by name.
      firstAt: now.location.name == _unknownZone
          ? tz.TZDateTime.from(firstAt, tz.UTC)
          : firstAt,
      exact: exact,
      showOnLockScreen: spec.showOnLockScreen,
      repeats: spec.repeats,
    );
  }

  static const _unknownZone = 'Device';

  /// The timezone named [name]. If the bundled database doesn't know it, a
  /// stand-in at the phone's current offset from UTC: a reminder then still
  /// arrives at the right time, but an hour out after the clocks change, until
  /// it's next scheduled.
  tz.Location _location(String name) {
    if (!_zonesLoaded) {
      tzdata.initializeTimeZones();
      _zonesLoaded = true;
    }
    try {
      return tz.getLocation(name);
    } on tz.LocationNotFoundException {
      return tz.Location(_unknownZone, [tz.minTime], [0], [
        tz.TimeZone(
          clock().timeZoneOffset,
          isDst: false,
          abbreviation: _unknownZone,
        ),
      ]);
    }
  }

  _StoredPlan _stored() {
    final json = store.getString(DeviceKeys.reminderPlan);
    if (json == null) return const _StoredPlan();
    try {
      return _StoredPlan.fromJson(jsonDecode(json) as Map<String, Object?>);
    } on Object {
      return const _StoredPlan();
    }
  }
}

class _StoredPlan {
  const _StoredPlan({
    this.specs = const [],
    this.timezone = '',
    this.exact = false,
  });

  factory _StoredPlan.fromJson(Map<String, Object?> json) => _StoredPlan(
    specs: [
      for (final spec in json['specs'] as List? ?? const [])
        ?ReminderSpec.fromJson((spec as Map).cast<String, Object?>()),
    ],
    timezone: json['timezone'] as String? ?? '',
    exact: json['exact'] == true,
  );

  final List<ReminderSpec> specs;
  final String timezone;
  final bool exact;

  Set<int> get ids => {for (final spec in specs) spec.id};

  Map<String, Object?> toJson() => {
    'specs': [for (final spec in specs) spec.toJson()],
    'timezone': timezone,
    'exact': exact,
  };
}
