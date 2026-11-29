import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// The user's app-lock settings (FR-ACC-07, FR-SET-01).
class AppLockSettings {
  const AppLockSettings({required this.enabled, required this.timeoutMinutes});

  final bool enabled;

  /// Minutes away from the app before it locks again. 0 locks every time.
  final int timeoutMinutes;
}

/// The settings live on the server (`appLock.enabled` and
/// `appLock.timeoutMinutes`, with their defaults in the backend's
/// defaults.yml). The phone keeps a copy so the lock works offline.
final appLockSettingsProvider =
    NotifierProvider<AppLockSettingsController, AppLockSettings>(
      AppLockSettingsController.new,
    );

class AppLockSettingsController extends Notifier<AppLockSettings> {
  static const _enabledKey = 'appLock.enabled';
  static const _timeoutKey = 'appLock.timeoutMinutes';

  @override
  AppLockSettings build() {
    final store = ref.read(deviceStoreProvider);
    // Before the first sync, lock on every switch away: the safe choice.
    return AppLockSettings(
      enabled: store.getBool(DeviceKeys.appLockEnabled) ?? true,
      timeoutMinutes: store.getInt(DeviceKeys.appLockTimeoutMinutes) ?? 0,
    );
  }

  /// Fetches the settings from the server.
  Future<void> sync() async {
    await _save(await ref.read(apiProvider).settings.getSettings());
  }

  /// Changes them on the server, then here.
  Future<void> update({bool? enabled, int? timeoutMinutes}) async {
    final response = await ref
        .read(apiProvider)
        .settings
        .patchSettings(
          body: {
            if (enabled != null) _enabledKey: JsonNode(enabled),
            if (timeoutMinutes != null) _timeoutKey: JsonNode(timeoutMinutes),
          },
        );
    await _save(response);
  }

  Future<void> _save(SettingsResponse response) async {
    final values = {
      for (final setting in response.settings ?? const <SettingValue>[])
        setting.key: setting.value,
    };
    final settings = AppLockSettings(
      enabled: values[_enabledKey] as bool? ?? state.enabled,
      timeoutMinutes:
          (values[_timeoutKey] as num?)?.toInt() ?? state.timeoutMinutes,
    );
    final store = ref.read(deviceStoreProvider);
    await store.setBool(DeviceKeys.appLockEnabled, settings.enabled);
    await store.setInt(
      DeviceKeys.appLockTimeoutMinutes,
      settings.timeoutMinutes,
    );
    state = settings;
  }
}
