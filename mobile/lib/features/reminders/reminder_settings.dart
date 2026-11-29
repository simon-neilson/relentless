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
    this.lockScreenDetails = false,
  });

  factory ReminderSettings.fromJson(Map<String, Object?> json) {
    const defaults = ReminderSettings();
    return ReminderSettings(
      morningEnabled: _bool(json[morningEnabledKey], defaults.morningEnabled),
      morningMinute: _minute(json[morningMinuteKey], defaults.morningMinute),
      eveningEnabled: _bool(json[eveningEnabledKey], defaults.eveningEnabled),
      eveningMinute: _minute(json[eveningMinuteKey], defaults.eveningMinute),
      lockScreenDetails: _bool(
        json[lockScreenDetailsKey],
        defaults.lockScreenDetails,
      ),
    );
  }

  // The keys in the backend's settings/defaults.yml.
  static const morningEnabledKey = 'reminders.morning.enabled';
  static const morningMinuteKey = 'reminders.morning.minuteOfDay';
  static const eveningEnabledKey = 'reminders.evening.enabled';
  static const eveningMinuteKey = 'reminders.evening.minuteOfDay';
  static const lockScreenDetailsKey = 'reminders.lockScreenDetails';

  static const minutesInDay = 24 * 60;

  final bool morningEnabled;
  final int morningMinute;
  final bool eveningEnabled;
  final int eveningMinute;

  /// Whether notifications may say what they're about (FR-NOT-02). Off by
  /// default, so nothing about the user's health reaches the lock screen.
  final bool lockScreenDetails;

  /// Whether any reminder is switched on.
  bool get anyEnabled => morningEnabled || eveningEnabled;

  Map<String, Object?> toJson() => {
    morningEnabledKey: morningEnabled,
    morningMinuteKey: morningMinute,
    eveningEnabledKey: eveningEnabled,
    eveningMinuteKey: eveningMinute,
    lockScreenDetailsKey: lockScreenDetails,
  };

  @override
  bool operator ==(Object other) =>
      other is ReminderSettings &&
      other.morningEnabled == morningEnabled &&
      other.morningMinute == morningMinute &&
      other.eveningEnabled == eveningEnabled &&
      other.eveningMinute == eveningMinute &&
      other.lockScreenDetails == lockScreenDetails;

  @override
  int get hashCode => Object.hash(
    morningEnabled,
    morningMinute,
    eveningEnabled,
    eveningMinute,
    lockScreenDetails,
  );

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
    bool? lockScreenDetails,
  }) async {
    final changes = <String, Object>{
      ReminderSettings.morningEnabledKey: ?morningEnabled,
      ReminderSettings.morningMinuteKey: ?morningMinute,
      ReminderSettings.eveningEnabledKey: ?eveningEnabled,
      ReminderSettings.eveningMinuteKey: ?eveningMinute,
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
        if (setting.key case final key? when key.startsWith('reminders.'))
          key: setting.value,
    });
    await ref
        .read(deviceStoreProvider)
        .setString(DeviceKeys.reminderSettings, jsonEncode(settings.toJson()));
    state = settings;
  }
}
