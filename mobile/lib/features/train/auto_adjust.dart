import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// The account's `training.autoAdjust` (SPEC §5.6): after a set falls short,
/// the next one is suggested a step lighter. Switched in the live session's
/// menu. The phone keeps a copy so the menu shows it right with no signal.
final autoAdjustProvider = NotifierProvider<AutoAdjustController, bool>(
  AutoAdjustController.new,
);

class AutoAdjustController extends Notifier<bool> {
  static const key = 'training.autoAdjust';

  @override
  bool build() {
    try {
      return ref.read(deviceStoreProvider).getBool(DeviceKeys.autoAdjust) ??
          true;
    } on Object {
      return true;
    }
  }

  /// Fetches the setting from the server.
  Future<void> sync() async {
    await _save(await ref.read(apiProvider).settings.getSettings());
  }

  /// Switches it for the account. Throws if the server can't be reached,
  /// since the suggestions come from the server.
  Future<void> set({required bool on}) async {
    final before = state;
    state = on;
    try {
      await _save(
        await ref
            .read(apiProvider)
            .settings
            .patchSettings(body: {key: JsonNode(on)}),
      );
    } on Object {
      state = before;
      rethrow;
    }
  }

  Future<void> _save(SettingsResponse response) async {
    final value = response.settings
        ?.where((setting) => setting.key == key)
        .firstOrNull
        ?.value;
    final on = value is bool ? value : state;
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.autoAdjust, on);
    state = on;
  }
}
