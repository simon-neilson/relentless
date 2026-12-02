import 'dart:convert';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:timezone/data/latest_all.dart' as tzdata;
import 'package:timezone/timezone.dart' as tz;

import '../../core/clock.dart';
import '../../core/device_store.dart';
import '../../core/device_timezone.dart';
import 'notification_gateway.dart';
import 'reminder_plan.dart';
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

  /// Schedules exactly [specs], cancelling any other reminder. What falls in
  /// [quiet] hours is held until they end, and [held] words the one
  /// notification that then says what was held (FR-NOT-04).
  Future<void> apply(
    List<ReminderSpec> specs, {
    List<QuietSpan> quiet = const [],
    HeldWording? held,
  }) async {
    final week = QuietWeek(quiet);
    await _apply(
      specs: specs,
      quiet: quiet,
      planned: planReminders(specs, quiet: week, held: held),
    );
  }

  Future<void> _apply({
    required List<ReminderSpec> specs,
    required List<QuietSpan> quiet,
    required List<PlannedReminder> planned,
  }) async {
    final previous = _stored();
    final timezone = await this.timezone();
    final location = _location(timezone);
    final now = tz.TZDateTime.from(clock(), location);
    final week = QuietWeek(quiet);

    final ids = {for (final one in planned) one.id};
    for (final id in previous.ids.difference(ids)) {
      await gateway.cancel(id);
    }
    var exact = planned.isNotEmpty && await gateway.exactAlarmsAllowed();
    for (final one in planned) {
      try {
        await gateway.schedule(_scheduled(one, now, week, exact: exact));
      } on ExactAlarmsNotAllowed {
        // The permission went between the check and here.
        exact = false;
        await gateway.schedule(_scheduled(one, now, week, exact: false));
      }
    }
    await store.setString(
      DeviceKeys.reminderPlan,
      jsonEncode(
        _StoredPlan(
          specs: specs,
          quiet: quiet,
          planned: planned,
          ids: ids,
          timezone: timezone,
          exact: exact,
        ).toJson(),
      ),
    );
  }

  /// What was scheduled last, as stored on the phone.
  List<ReminderSpec> get storedSpecs => _stored().specs;

  /// Schedules the stored reminders again. One that shows just once is left
  /// out: it may have shown already, and the app works it out afresh when
  /// it's next opened.
  Future<void> reschedule() => _again(_stored());

  /// Schedules the stored reminders again if the phone's timezone has changed
  /// since they were scheduled, or whether exact alarms are allowed has.
  /// Returns whether it did.
  Future<bool> rescheduleIfStale() async {
    final stored = _stored();
    if (stored.planned.isEmpty) return false;
    final timezone = await this.timezone();
    final exact = await gateway.exactAlarmsAllowed();
    if (timezone == stored.timezone && exact == stored.exact) return false;
    await _again(stored);
    return true;
  }

  Future<void> _again(_StoredPlan stored) => _apply(
    specs: [
      for (final spec in stored.specs)
        if (spec.repeats) spec,
    ],
    quiet: stored.quiet,
    planned: [
      for (final one in stored.planned)
        if (one.repeats) one,
    ],
  );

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

  /// The first time after [now] that it's [minuteOfDay] on ISO [weekday].
  static tz.TZDateTime nextOn(int weekday, int minuteOfDay, tz.TZDateTime now) {
    final ahead = (weekday - now.weekday) % 7;
    final on = tz.TZDateTime(
      now.location,
      now.year,
      now.month,
      now.day + ahead,
      minuteOfDay ~/ 60,
      minuteOfDay % 60,
    );
    return on.isAfter(now)
        ? on
        : tz.TZDateTime(
            now.location,
            now.year,
            now.month,
            now.day + ahead + 7,
            minuteOfDay ~/ 60,
            minuteOfDay % 60,
          );
  }

  ScheduledReminder _scheduled(
    PlannedReminder one,
    tz.TZDateTime now,
    QuietWeek quiet, {
    required bool exact,
  }) {
    final weekday = one.weekday;
    var firstAt = weekday == null
        ? nextAt(one.minuteOfDay, now)
        : nextOn(weekday, one.minuteOfDay, now);
    if (one.skipToday && _sameDay(firstAt, now)) {
      firstAt = weekday == null
          ? nextAt(one.minuteOfDay, firstAt)
          : nextOn(weekday, one.minuteOfDay, firstAt);
    }
    if (!one.repeats) {
      // Shown just once: if that falls in quiet hours, it waits for them to
      // end (FR-NOT-04).
      final until = quiet.heldUntil(
        minuteOfWeek(firstAt.weekday, firstAt.hour * 60 + firstAt.minute),
      );
      if (until != null) {
        firstAt = nextOn(until ~/ (24 * 60) + 1, until % (24 * 60), firstAt);
      }
    }
    return ScheduledReminder(
      id: one.id,
      channelId: one.channelId,
      channelName: one.channelName,
      title: one.title,
      body: one.body,
      payload: one.payload,
      // Android needs a timezone it knows by name.
      firstAt: now.location.name == _unknownZone
          ? tz.TZDateTime.from(firstAt, tz.UTC)
          : firstAt,
      exact: exact,
      showOnLockScreen: one.showOnLockScreen,
      repeats: one.repeats,
      weekly: weekday != null,
    );
  }

  static bool _sameDay(tz.TZDateTime a, tz.TZDateTime b) =>
      a.year == b.year && a.month == b.month && a.day == b.day;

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
    this.quiet = const [],
    this.planned = const [],
    this.ids = const {},
    this.timezone = '',
    this.exact = false,
  });

  factory _StoredPlan.fromJson(Map<String, Object?> json) {
    final specs = [
      for (final spec in json['specs'] as List? ?? const [])
        ?ReminderSpec.fromJson((spec as Map).cast<String, Object?>()),
    ];
    final quiet = [
      for (final span in json['quiet'] as List? ?? const [])
        ?QuietSpan.fromJson((span as Map).cast<String, Object?>()),
    ];
    final planned = json['planned'] is List
        ? [
            for (final one in json['planned']! as List)
              ?PlannedReminder.fromJson((one as Map).cast<String, Object?>()),
          ]
        // Stored by a version before reminders had days: planned afresh.
        : planReminders(specs, quiet: QuietWeek(quiet));
    return _StoredPlan(
      specs: specs,
      quiet: quiet,
      planned: planned,
      ids: json['ids'] is List
          ? {for (final id in json['ids']! as List) id as int}
          // That version's ids: one for each kind.
          : {for (final spec in specs) spec.kind.notificationId},
      timezone: json['timezone'] as String? ?? '',
      exact: json['exact'] == true,
    );
  }

  final List<ReminderSpec> specs;
  final List<QuietSpan> quiet;
  final List<PlannedReminder> planned;

  /// The notification ids set, to cancel those no longer wanted.
  final Set<int> ids;

  final String timezone;
  final bool exact;

  Map<String, Object?> toJson() => {
    'specs': [for (final spec in specs) spec.toJson()],
    'quiet': [for (final span in quiet) span.toJson()],
    'planned': [for (final one in planned) one.toJson()],
    'ids': ids.toList()..sort(),
    'timezone': timezone,
    'exact': exact,
  };
}
