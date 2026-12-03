import 'dart:convert';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// The user's reminder settings (FR-NOT-01, FR-NOT-02, FR-SET-01).
///
/// A time is minutes after midnight on the phone's clock, as the server
/// stores it: 420 is 7:00 am.
@immutable
class ReminderSettings {
  const ReminderSettings({
    this.morningEnabled = true,
    this.morningMinute = 7 * 60,
    this.eveningEnabled = true,
    this.eveningMinute = 20 * 60 + 30,
    this.eveningSetByUser = false,
    this.eveningFoodDays = 7,
    this.measurementsEnabled = true,
    this.measurementsMinute = 7 * 60 + 15,
    this.unloggedEnabled = true,
    this.unloggedMinute = 12 * 60,
    this.unloggedWindowDays = 14,
    this.lockScreenDetails = false,
  });

  factory ReminderSettings.fromJson(Map<String, Object?> json) {
    const d = ReminderSettings();
    return ReminderSettings(
      morningEnabled: _bool(json[morningEnabledKey], d.morningEnabled),
      morningMinute: _minute(json[morningMinuteKey], d.morningMinute),
      eveningEnabled: _bool(json[eveningEnabledKey], d.eveningEnabled),
      eveningMinute: _minute(json[eveningMinuteKey], d.eveningMinute),
      eveningSetByUser: _bool(json[eveningSetByUserKey], d.eveningSetByUser),
      eveningFoodDays: switch (json[eveningFoodDaysKey]) {
        final num days when days >= 1 => days.toInt(),
        _ => d.eveningFoodDays,
      },
      measurementsEnabled: _bool(
        json[measurementsEnabledKey],
        d.measurementsEnabled,
      ),
      measurementsMinute: _minute(
        json[measurementsMinuteKey],
        d.measurementsMinute,
      ),
      unloggedEnabled: _bool(json[unloggedEnabledKey], d.unloggedEnabled),
      unloggedMinute: _minute(json[unloggedMinuteKey], d.unloggedMinute),
      unloggedWindowDays: switch (json[unloggedWindowKey]) {
        final num days when days >= 0 && days <= 90 => days.toInt(),
        _ => d.unloggedWindowDays,
      },
      lockScreenDetails: _bool(json[lockScreenDetailsKey], d.lockScreenDetails),
    );
  }

  // The keys in the backend's settings/defaults.yml.
  static const morningEnabledKey = 'reminders.morning.enabled';
  static const morningMinuteKey = 'reminders.morning.minuteOfDay';
  static const eveningEnabledKey = 'reminders.evening.enabled';
  static const eveningMinuteKey = 'reminders.evening.minuteOfDay';
  static const eveningFoodDaysKey = 'reminders.evening.foodRecentDays';

  /// Kept on the phone only: whether the user has set the evening nudge
  /// themselves, from the server's `overridden` (FR-NOT-01).
  static const eveningSetByUserKey = 'reminders.evening.setByUser';
  static const measurementsEnabledKey = 'reminders.measurements.enabled';
  static const measurementsMinuteKey = 'reminders.measurements.minuteOfDay';
  static const unloggedEnabledKey = 'reminders.unlogged.enabled';
  static const unloggedMinuteKey = 'reminders.unlogged.minuteOfDay';
  static const lockScreenDetailsKey = 'reminders.lockScreenDetails';

  /// How far back prompts for unlogged days look (FR-BACK-07). Shared with
  /// the coach's own prompts, so it isn't under `reminders.`.
  static const unloggedWindowKey = 'gaps.promptWindowDays';

  /// Every key these settings are read from.
  static bool isKey(String key) =>
      key.startsWith('reminders.') || key == unloggedWindowKey;

  static const minutesInDay = 24 * 60;

  final bool morningEnabled;
  final int morningMinute;
  final bool eveningEnabled;
  final int eveningMinute;

  /// Whether the user switched the evening nudge on or off themselves. If not,
  /// it's on only while they log food, and a goal nudge comes instead
  /// (FR-NOT-01).
  final bool eveningSetByUser;

  /// Food logged within this many days turns the evening nudge on.
  final int eveningFoodDays;

  /// Measurement reminders, for types that don't sync from a device.
  final bool measurementsEnabled;
  final int measurementsMinute;

  /// The prompt for recent days with nothing logged.
  final bool unloggedEnabled;
  final int unloggedMinute;

  /// How many days back, before today, count as recent.
  final int unloggedWindowDays;

  /// Whether notifications may say what they're about (FR-NOT-02). Off by
  /// default, so nothing about the user's health reaches the lock screen.
  final bool lockScreenDetails;

  /// Whether any reminder is switched on.
  bool get anyEnabled =>
      morningEnabled ||
      eveningEnabled ||
      measurementsEnabled ||
      unloggedEnabled;

  Map<String, Object?> toJson() => {
    morningEnabledKey: morningEnabled,
    morningMinuteKey: morningMinute,
    eveningEnabledKey: eveningEnabled,
    eveningMinuteKey: eveningMinute,
    eveningSetByUserKey: eveningSetByUser,
    eveningFoodDaysKey: eveningFoodDays,
    measurementsEnabledKey: measurementsEnabled,
    measurementsMinuteKey: measurementsMinute,
    unloggedEnabledKey: unloggedEnabled,
    unloggedMinuteKey: unloggedMinute,
    unloggedWindowKey: unloggedWindowDays,
    lockScreenDetailsKey: lockScreenDetails,
  };

  @override
  bool operator ==(Object other) =>
      other is ReminderSettings && mapEquals(other.toJson(), toJson());

  @override
  int get hashCode => Object.hashAll(toJson().values);

  static bool _bool(Object? value, bool fallback) =>
      value is bool ? value : fallback;

  static int _minute(Object? value, int fallback) {
    if (value is! num) return fallback;
    final minute = value.toInt();
    return minute >= 0 && minute < minutesInDay ? minute : fallback;
  }
}

/// The settings live on the server, with their defaults in the backend's
/// defaults.yml. The phone keeps a copy, so the Settings screen opens with the
/// right values offline.
final reminderSettingsProvider =
    NotifierProvider<ReminderSettingsController, ReminderSettings>(
      ReminderSettingsController.new,
    );

class ReminderSettingsController extends Notifier<ReminderSettings> {
  @override
  ReminderSettings build() {
    final cached = ref
        .read(deviceStoreProvider)
        .getString(DeviceKeys.reminderSettings);
    if (cached == null) return const ReminderSettings();
    try {
      return ReminderSettings.fromJson(
        jsonDecode(cached) as Map<String, Object?>,
      );
    } on Object {
      return const ReminderSettings();
    }
  }

  /// Fetches the settings from the server.
  Future<void> sync() async {
    await _save(await ref.read(apiProvider).settings.getSettings());
  }

  /// Changes them on the server, then here.
  Future<void> change({
    bool? morningEnabled,
    int? morningMinute,
    bool? eveningEnabled,
    int? eveningMinute,
    bool? measurementsEnabled,
    int? measurementsMinute,
    bool? unloggedEnabled,
    int? unloggedMinute,
    bool? lockScreenDetails,
  }) async {
    final changes = <String, Object>{
      ReminderSettings.morningEnabledKey: ?morningEnabled,
      ReminderSettings.morningMinuteKey: ?morningMinute,
      ReminderSettings.eveningEnabledKey: ?eveningEnabled,
      ReminderSettings.eveningMinuteKey: ?eveningMinute,
      ReminderSettings.measurementsEnabledKey: ?measurementsEnabled,
      ReminderSettings.measurementsMinuteKey: ?measurementsMinute,
      ReminderSettings.unloggedEnabledKey: ?unloggedEnabled,
      ReminderSettings.unloggedMinuteKey: ?unloggedMinute,
      ReminderSettings.lockScreenDetailsKey: ?lockScreenDetails,
    };
    final response = await ref
        .read(apiProvider)
        .settings
        .patchSettings(
          body: {
            for (final MapEntry(:key, :value) in changes.entries)
              key: JsonNode(value),
          },
        );
    await _save(response);
  }

  Future<void> _save(SettingsResponse response) async {
    final settings = ReminderSettings.fromJson({
      // What the phone has, for any key the server leaves out.
      ...state.toJson(),
      for (final setting in response.settings ?? const <SettingValue>[])
        if (setting.key case final key? when ReminderSettings.isKey(key))
          key: setting.value,
      for (final setting in response.settings ?? const <SettingValue>[])
        if (setting.key == ReminderSettings.eveningEnabledKey)
          ReminderSettings.eveningSetByUserKey: setting.overridden ?? false,
    });
    await ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.reminderSettings, jsonEncode(settings.toJson()));
    state = settings;
  }
}
