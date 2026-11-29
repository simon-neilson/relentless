import 'package:flutter/foundation.dart';

import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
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
  unlogged(notificationId: 9104, needsFacts: true);

  const ReminderKind({required this.notificationId, this.needsFacts = false});

  /// Reminders keep to the ids 9100–9999, so other features' notifications
  /// (the rest timer, say) can't collide with them or be cancelled by them.
  final int notificationId;

  /// Whether it depends on [ReminderFacts], which need the API.
  final bool needsFacts;

  /// Where tapping the reminder goes.
  String get route => switch (this) {
    // INTEGRATION(M8): open the briefing screen itself once it has a route.
    // Until then this is the Coach tab, where today's briefing will live.
    ReminderKind.morning => AppRoutes.coach,
    ReminderKind.evening => AppRoutes.log,
    // INTEGRATION(M4): open the quick measurement form, and the back-fill
    // for unlogged days, once Log has routes for them.
    ReminderKind.measurements => AppRoutes.log,
    ReminderKind.unlogged => AppRoutes.log,
  };

  /// The kind a notification's payload names, or null if it isn't one of ours.
  static ReminderKind? fromPayload(String? payload) {
    for (final kind in values) {
      if (kind.name == payload) return kind;
    }
    return null;
  }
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

  int get id => kind.notificationId;

  Map<String, Object?> toJson() => {
    'kind': kind.name,
    'minuteOfDay': minuteOfDay,
    'title': title,
    'body': body,
    'channelName': channelName,
    'showOnLockScreen': showOnLockScreen,
    'repeats': repeats,
    'skipToday': skipToday,
  };

  @override
  bool operator ==(Object other) =>
      other is ReminderSpec &&
      other.kind == kind &&
      other.minuteOfDay == minuteOfDay &&
      other.title == title &&
      other.body == body &&
      other.channelName == channelName &&
      other.showOnLockScreen == showOnLockScreen;

  @override
  int get hashCode => Object.hash(
    kind,
    minuteOfDay,
    title,
    body,
    channelName,
    showOnLockScreen,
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
List<ReminderSpec> buildReminderSpecs(
  ReminderSettings settings,
  AppLocalizations l10n, {
  ReminderFacts? facts,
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
    if (settings.eveningEnabled)
      ReminderSpec(
        kind: ReminderKind.evening,
        minuteOfDay: settings.eveningMinute,
        title: l10n.reminderEveningNotificationTitle,
        body: l10n.reminderEveningNotificationBody,
        channelName: l10n.reminderEveningChannel,
        showOnLockScreen: details,
      ),
    if (settings.measurementsEnabled &&
        facts != null &&
        facts.dueMeasurements.isNotEmpty)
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
    if (settings.unloggedEnabled && facts != null && facts.unloggedDays > 0)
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
