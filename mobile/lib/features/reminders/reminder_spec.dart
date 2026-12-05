import 'package:flutter/foundation.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import 'own_reminders.dart';
import 'reminder_facts.dart';
import 'reminder_settings.dart';

/// The reminders the app schedules (FR-NOT-01).
enum ReminderKind {
  /// Opens the briefing.
  morning(notificationId: 9101),

  /// A nudge to finish logging the day.
  evening(notificationId: 9102),

  /// The measurements the user takes by hand (not ones a device syncs).
  measurements(notificationId: 9103, needsFacts: true),

  /// Recent days with nothing logged (FR-BACK-07). Shown once, not daily.
  unlogged(notificationId: 9104, needsFacts: true),

  /// A goal that's one push from done, at the evening nudge's time, for
  /// someone the logging nudge isn't on for (FR-NOT-01). Shown once, not
  /// daily, since it's only as current as the last time the app looked.
  goal(notificationId: 9105, needsFacts: true),

  /// One of the user's own (FR-NOT-03). Its payload is where it opens.
  custom(notificationId: 9100);

  const ReminderKind({required this.notificationId, this.needsFacts = false});

  /// Its notification's id when it comes every day: 9101 to 9104. On some
  /// days of the week, it has a block of ids instead ([plannedId]).
  final int notificationId;

  /// Whether it depends on [ReminderFacts], which need the API.
  final bool needsFacts;

  /// Where tapping the reminder goes.
  String get route => switch (this) {
    // Today's briefing is the top of the Coach tab.
    ReminderKind.morning => AppRoutes.coach,
    ReminderKind.evening => AppRoutes.log,
    ReminderKind.measurements => AppRoutes.logStart(LogStart.measurement),
    ReminderKind.unlogged => AppRoutes.logStart(LogStart.backfill),
    ReminderKind.goal => AppRoutes.today,
    ReminderKind.custom => AppRoutes.today,
  };

  /// The kind a notification's payload names, or null if it isn't one of ours.
  static ReminderKind? fromPayload(String? payload) {
    for (final kind in values) {
      if (kind.name == payload) return kind;
    }
    return null;
  }
}

/// A payload that opens [route]: a reminder of the user's own.
String routePayload(String route) => '$_routePrefix$route';

const _routePrefix = 'route:';

/// Where tapping a reminder with [payload] goes, or null if it isn't ours.
String? reminderRoute(String? payload) {
  if (payload != null && payload.startsWith('$_routePrefix/')) {
    return payload.substring(_routePrefix.length);
  }
  return ReminderKind.fromPayload(payload)?.route;
}

/// One reminder to schedule: what it says and when, on the phone's own clock.
///
/// It holds no timezone and no instant, so the same spec can be scheduled
/// again after the phone changes timezone. It's kept on the phone as JSON.
@immutable
class ReminderSpec {
  const ReminderSpec({
    required this.kind,
    required this.minuteOfDay,
    required this.title,
    required this.body,
    required this.channelName,
    required this.showOnLockScreen,
    this.repeats = true,
    this.skipToday = false,
    this.days = const {},
    this.slot = 0,
    this.route,
    this.label,
  });

  /// Null when the stored JSON isn't a reminder this version knows.
  static ReminderSpec? fromJson(Map<String, Object?> json) {
    final kind = ReminderKind.fromPayload(json['kind'] as String?);
    final minuteOfDay = json['minuteOfDay'];
    final title = json['title'];
    final body = json['body'];
    final channelName = json['channelName'];
    if (kind == null ||
        minuteOfDay is! int ||
        minuteOfDay < 0 ||
        minuteOfDay >= ReminderSettings.minutesInDay ||
        title is! String ||
        body is! String ||
        channelName is! String) {
      return null;
    }
    return ReminderSpec(
      kind: kind,
      minuteOfDay: minuteOfDay,
      title: title,
      body: body,
      channelName: channelName,
      showOnLockScreen: json['showOnLockScreen'] == true,
      repeats: json['repeats'] != false,
      skipToday: json['skipToday'] == true,
      days: {
        for (final day in json['days'] as List? ?? const [])
          if (day is int && day >= 1 && day <= 7) day,
      },
      slot: json['slot'] as int? ?? 0,
      route: json['route'] as String?,
      label: json['label'] as String?,
    );
  }

  final ReminderKind kind;

  /// Every day at this many minutes after midnight.
  final int minuteOfDay;

  final String title;
  final String body;

  /// The name Android's notification settings show for this kind of reminder.
  final String channelName;

  /// Whether Android may show the text on a locked screen (FR-NOT-02).
  final bool showOnLockScreen;

  /// Every day, or just the next time the clock reads [minuteOfDay].
  final bool repeats;

  /// Starts tomorrow even if [minuteOfDay] is still to come today: today's is
  /// already done.
  final bool skipToday;

  /// The ISO weekdays it comes on, Monday 1 to Sunday 7. Empty for every day.
  final Set<int> days;

  /// Which of the user's own it is, from 0, for its notification ids.
  final int slot;

  /// Where tapping it goes, for one of the user's own.
  final String? route;

  /// What it's called where quiet hours list what they held.
  final String? label;

  /// The days it comes on, Monday first.
  List<int> get everyDay =>
      days.isEmpty ? const [1, 2, 3, 4, 5, 6, 7] : (days.toList()..sort());

  /// Its notification's id when it comes every day, for a built-in one.
  int get id => kind.notificationId;

  /// What tapping it hands back.
  String get payload => route == null ? kind.name : routePayload(route!);

  /// Android's channel for it: one for each built-in reminder, one for all
  /// the user's own.
  String get channelKey => kind.name;

  String get heldLabel => label ?? channelName;

  Map<String, Object?> toJson() => {
    'kind': kind.name,
    'minuteOfDay': minuteOfDay,
    'title': title,
    'body': body,
    'channelName': channelName,
    'showOnLockScreen': showOnLockScreen,
    'repeats': repeats,
    'skipToday': skipToday,
    'days': days.toList()..sort(),
    'slot': slot,
    'route': route,
    'label': label,
  };

  @override
  bool operator ==(Object other) =>
      other is ReminderSpec &&
      other.kind == kind &&
      other.minuteOfDay == minuteOfDay &&
      other.title == title &&
      other.body == body &&
      other.channelName == channelName &&
      other.showOnLockScreen == showOnLockScreen &&
      other.repeats == repeats &&
      other.skipToday == skipToday &&
      setEquals(other.days, days) &&
      other.slot == slot &&
      other.route == route &&
      other.label == label;

  @override
  int get hashCode => Object.hash(
    kind,
    minuteOfDay,
    title,
    body,
    channelName,
    showOnLockScreen,
    repeats,
    skipToday,
    Object.hashAllUnordered(days),
    slot,
    route,
    label,
  );

  @override
  String toString() => 'ReminderSpec(${toJson()})';
}

/// The reminders [settings] ask for, worded with [l10n].
///
/// The measurement and unlogged-day reminders depend on [facts]. Without them
/// (offline, say) those two are left out, and the caller decides what to keep.
///
/// With [ReminderSettings.lockScreenDetails] off, the text never says anything
/// about the user's health, such as which measurements are due, and Android is
/// told to hide it on a locked screen as well (FR-NOT-02).
///
/// The user's [own] reminders come after the built-in ones (FR-NOT-03). Their
/// name is their title, and Android hides it on a locked screen unless
/// [ReminderSettings.lockScreenDetails] is on. One tied to a habit or a
/// session skips [today] if that's already ticked or done.
List<ReminderSpec> buildReminderSpecs(
  ReminderSettings settings,
  AppLocalizations l10n, {
  ReminderFacts? facts,
  OwnReminders? own,
  String? today,
}) {
  final details = settings.lockScreenDetails;
  return [
    if (settings.morningEnabled)
      ReminderSpec(
        kind: ReminderKind.morning,
        minuteOfDay: settings.morningMinute,
        title: l10n.reminderMorningNotificationTitle,
        body: l10n.reminderMorningNotificationBody,
        channelName: l10n.reminderMorningChannel,
        showOnLockScreen: details,
      ),
    ..._eveningSpecs(settings, l10n, facts),
    if (facts != null) ..._factSpecs(settings, l10n, facts),
    if (own != null) ..._ownSpecs(own, l10n, details: details, today: today),
  ];
}

/// The logging nudge, or in its place a goal nudge.
List<ReminderSpec> _eveningSpecs(
  ReminderSettings settings,
  AppLocalizations l10n,
  ReminderFacts? facts,
) {
  final details = settings.lockScreenDetails;
  // The logging nudge follows logging unless the user set it (FR-NOT-01).
  final evening =
      settings.eveningEnabled &&
      (settings.eveningSetByUser || (facts?.foodLoggedRecently ?? true));
  // Without it, a goal nudge, unless the user switched the nudge off.
  final goal =
      !evening && (settings.eveningEnabled || !settings.eveningSetByUser)
      ? facts?.goalNudge
      : null;
  return [
    if (evening)
      ReminderSpec(
        kind: ReminderKind.evening,
        minuteOfDay: settings.eveningMinute,
        title: l10n.reminderEveningNotificationTitle,
        body: l10n.reminderEveningNotificationBody,
        channelName: l10n.reminderEveningChannel,
        showOnLockScreen: details,
      ),
    if (goal != null)
      ReminderSpec(
        kind: ReminderKind.goal,
        minuteOfDay: settings.eveningMinute,
        title: l10n.reminderGoalNotificationTitle,
        body: details
            ? l10n.reminderGoalNotificationDetails(goal)
            : l10n.reminderGoalNotificationBody,
        channelName: l10n.reminderGoalChannel,
        showOnLockScreen: details,
        repeats: false,
      ),
  ];
}

/// The measurement and unlogged-day reminders, which need [facts].
List<ReminderSpec> _factSpecs(
  ReminderSettings settings,
  AppLocalizations l10n,
  ReminderFacts facts,
) {
  final details = settings.lockScreenDetails;
  return [
    if (settings.measurementsEnabled && facts.dueMeasurements.isNotEmpty)
      ReminderSpec(
        kind: ReminderKind.measurements,
        minuteOfDay: settings.measurementsMinute,
        title: l10n.reminderMeasurementsNotificationTitle,
        body: details
            ? l10n.reminderMeasurementsNotificationDetails(
                facts.dueMeasurements.join(', '),
              )
            : l10n.reminderMeasurementsNotificationBody,
        channelName: l10n.reminderMeasurementsChannel,
        showOnLockScreen: details,
        skipToday: facts.measuredToday,
      ),
    if (settings.unloggedEnabled && facts.unloggedDays > 0)
      ReminderSpec(
        kind: ReminderKind.unlogged,
        minuteOfDay: settings.unloggedMinute,
        title: l10n.reminderUnloggedNotificationTitle,
        body: details
            ? l10n.reminderUnloggedNotificationDetails(facts.unloggedDays)
            : l10n.reminderUnloggedNotificationBody,
        channelName: l10n.reminderUnloggedChannel,
        showOnLockScreen: details,
        repeats: false,
      ),
  ];
}

/// The user's own reminders, after the built-in ones (FR-NOT-03).
List<ReminderSpec> _ownSpecs(
  OwnReminders own,
  AppLocalizations l10n, {
  required bool details,
  required String? today,
}) => [
  for (final (slot, reminder) in own.reminders.indexed)
    if (reminder.days.isNotEmpty)
      ReminderSpec(
        kind: ReminderKind.custom,
        slot: slot,
        minuteOfDay: reminder.minuteOfDay,
        days: reminder.days.length == 7 ? const {} : reminder.days,
        title: reminder.name,
        body: switch (reminder.tied ? reminder.tie : null) {
          OwnReminderTie.habit => l10n.reminderOwnHabitBody,
          OwnReminderTie.session => l10n.reminderOwnSessionBody,
          OwnReminderTie.goal => l10n.reminderOwnGoalBody,
          null => l10n.reminderOwnBody,
        },
        channelName: l10n.reminderOwnChannel,
        showOnLockScreen: details,
        route: ownReminderRoute(reminder),
        label: reminder.name,
        skipToday: reminder.done && today != null && own.date == today,
      ),
];

/// Where tapping one of the user's own reminders goes: Log with the habit
/// ready to tick, the session in Train, or the goal on Today. Tied to
/// nothing, or to something that's gone, it opens Today.
String ownReminderRoute(OwnReminder reminder) {
  if (!reminder.tied) return AppRoutes.today;
  return switch (reminder.tie!) {
    OwnReminderTie.habit => AppRoutes.logHabit(
      reminder.tieId!,
      reminder.tieName!,
    ),
    OwnReminderTie.session => AppRoutes.trainStartSession(
      reminder.tieId!,
      reminder.tieName!,
    ),
    OwnReminderTie.goal => AppRoutes.todayGoal(reminder.tieId!),
  };
}
