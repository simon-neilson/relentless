import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../health_connect/sync/health_synced_measurements.dart';
import 'reminder_settings.dart';

/// What the measurement and unlogged-day reminders need to know about the
/// user's recent logging, gathered when the reminders are scheduled. Nothing
/// is pushed, so a reminder can only be as current as the last time the app
/// looked.
@immutable
class ReminderFacts {
  const ReminderFacts({
    this.dueMeasurements = const [],
    this.measuredToday = false,
    this.unloggedDays = 0,
    this.foodLoggedRecently = true,
    this.goalNudge,
  });

  /// The labels of the measurement types the user takes by hand, in the
  /// order they were last taken. Empty when there are none to remind about.
  final List<String> dueMeasurements;

  /// Whether every one of [dueMeasurements] has been logged today already,
  /// so today's reminder can be skipped.
  final bool measuredToday;

  /// Recent days, before today, with nothing logged (FR-BACK-07).
  final int unloggedDays;

  /// Whether food was logged within `reminders.evening.foodRecentDays`, which
  /// turns the evening logging nudge on unless the user set it (FR-NOT-01).
  /// True when unknown, as before.
  final bool foodLoggedRecently;

  /// The name of a goal shown on Today that's one push from done today: a
  /// daily habit not yet ticked, or a daily figure at least half way to its
  /// target. Null when there's none (FR-NOT-01).
  final String? goalNudge;

  @override
  bool operator ==(Object other) =>
      other is ReminderFacts &&
      listEquals(other.dueMeasurements, dueMeasurements) &&
      other.measuredToday == measuredToday &&
      other.unloggedDays == unloggedDays &&
      other.foodLoggedRecently == foodLoggedRecently &&
      other.goalNudge == goalNudge;

  @override
  int get hashCode => Object.hash(
    Object.hashAll(dueMeasurements),
    measuredToday,
    unloggedDays,
    foodLoggedRecently,
    goalNudge,
  );
}

/// Which measurement types arrive from a device, so they get no reminder
/// (FR-DEV-09).
abstract interface class DeviceSyncedMeasurements {
  /// Measurement type keys, such as `weight` or `blood_pressure`.
  Future<Set<String>> typeKeys();
}

/// No device types. For tests; the app uses the Health Connect sync's answer.
class UnwiredDeviceSyncedMeasurements implements DeviceSyncedMeasurements {
  const UnwiredDeviceSyncedMeasurements();

  @override
  Future<Set<String>> typeKeys() async => const {};
}

/// The Health Connect sync's answer: the types it has turned on and synced.
final deviceSyncedMeasurementsProvider = Provider<DeviceSyncedMeasurements>(
  (ref) => HealthSyncedMeasurements(ref.watch(syncBackendProvider)),
);

/// Gathers [ReminderFacts], for the dates on the phone's calendar.
abstract interface class ReminderFactsSource {
  /// Throws when the API can't be reached.
  Future<ReminderFacts> load(ReminderSettings settings, DateTime now);
}

final reminderFactsSourceProvider = Provider<ReminderFactsSource>(
  (ref) => ApiReminderFacts(
    api: ref.watch(apiProvider),
    synced: ref.watch(deviceSyncedMeasurementsProvider),
  ),
);

/// [ReminderFacts] from the API.
///
/// - A measurement type gets a reminder if the user has logged it by hand in
///   the last [lookbackDays] and it doesn't sync from a device. A reading
///   from Health Connect in that time counts as syncing.
/// - The unlogged days are the API's gaps: recent days with nothing logged,
///   after the user started using the app.
class ApiReminderFacts implements ReminderFactsSource {
  ApiReminderFacts({required this.api, required this.synced});

  /// How far back a measurement type counts as one the user takes.
  static const lookbackDays = 30;

  final RelentlessApi api;
  final DeviceSyncedMeasurements synced;

  @override
  Future<ReminderFacts> load(ReminderSettings settings, DateTime now) async {
    final today = DateTime(now.year, now.month, now.day);
    final eveningRule = !settings.eveningSetByUser;
    final (measurements, unloggedDays, food, goal) = await (
      settings.measurementsEnabled
          ? _measurements(today)
          : Future.value((const <String>[], false)),
      settings.unloggedEnabled && settings.unloggedWindowDays > 0
          ? _unloggedDays()
          : Future.value(0),
      eveningRule
          ? _foodLoggedSince(today, settings.eveningFoodDays)
          : Future.value(true),
      eveningRule || !settings.eveningEnabled
          ? _goalNudge(today)
          : Future<String?>.value(),
    ).wait;
    return ReminderFacts(
      dueMeasurements: measurements.$1,
      measuredToday: measurements.$2,
      unloggedDays: unloggedDays,
      foodLoggedRecently: food,
      goalNudge: goal,
    );
  }

  /// Whether any food was logged in the last [days] days, today included.
  /// True when it can't be told, so the nudge stays as it was.
  Future<bool> _foodLoggedSince(DateTime today, int days) async {
    try {
      final response = await api.entries.getEntries(
        from: _date(today.subtract(Duration(days: days - 1))),
        to: _date(today),
        kinds: const [GetApiV1EntriesKindsItem.food],
      );
      return [...?response.entries]
          .any((e) => e.kind == EntryKind.food && e.deleted != true);
    } on Object {
      return true;
    }
  }

  /// A goal on Today that's one push from done today, worst first as the
  /// server orders them: a daily habit not yet ticked, or a daily figure at
  /// least half way to its target (FR-NOT-01).
  Future<String?> _goalNudge(DateTime today) async {
    final GoalsResponse response;
    try {
      response = await api.goals.getGoals(date: _date(today));
    } on Object {
      return null;
    }
    for (final goal in [...?response.goals]) {
      if (goal.showOnToday == false ||
          goal.cadence != GoalProgressCadence.daily ||
          goal.status != GoalProgressStatus.toGo) {
        continue;
      }
      final close = goal.kind == GoalProgressKind.habit
          ? goal.ticked != true
          : (goal.progress ?? 0) >= 0.5;
      if (close) return goal.name;
    }
    return null;
  }

  Future<(List<String>, bool)> _measurements(DateTime today) async {
    final (response, deviceKeys) = await (
      api.entries.getEntries(
        from: _date(today.subtract(const Duration(days: lookbackDays))),
        to: _date(today),
        kinds: const [GetApiV1EntriesKindsItem.measurement],
      ),
      synced.typeKeys(),
    ).wait;

    final fromDevice = {...deviceKeys};
    final byHand = <String, String>{}; // key → label, most recent first
    final takenToday = <String>{};
    final entries = [...?response.entries]
      ..sort((a, b) => (b.occurredOn ?? '').compareTo(a.occurredOn ?? ''));
    for (final entry in entries) {
      final measurement = entry.measurement;
      final key = measurement?.typeKey;
      if (key == null || entry.deleted == true) continue;
      if (entry.source == EntrySource.healthConnect) {
        fromDevice.add(key);
        continue;
      }
      byHand.putIfAbsent(key, () => measurement?.label ?? key);
      if (entry.occurredOn == _date(today)) takenToday.add(key);
    }
    byHand.removeWhere((key, _) => fromDevice.contains(key));
    return (
      byHand.values.toList(),
      byHand.isNotEmpty && byHand.keys.every(takenToday.contains),
    );
  }

  /// The API decides which days count: within `gaps.promptWindowDays`, not
  /// today, and only after the user started using the app, so nobody is
  /// asked about the time before they'd logged anything (FR-BACK-07).
  Future<int> _unloggedDays() async {
    final gaps = await api.entries.getDaysGaps();
    return gaps.days?.length ?? 0;
  }

  static String _date(DateTime day) =>
      '${day.year.toString().padLeft(4, '0')}-'
      '${day.month.toString().padLeft(2, '0')}-'
      '${day.day.toString().padLeft(2, '0')}';
}
