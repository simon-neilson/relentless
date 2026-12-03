import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// Whether the Goals layout is on (SPEC §7.3, D51): Today, Goals, ＋, your
/// categories and Coach in the bottom bar, in place of Today, Log, your
/// categories, Trends and Coach.
///
/// It's the account's `ui.goalsLayout` setting, switched in Settings → Menu
/// while the layout is behind a switch. The phone keeps a copy so the bar is
/// right from the first frame.
final goalsLayoutProvider = NotifierProvider<GoalsLayoutController, bool>(
  GoalsLayoutController.new,
);

class GoalsLayoutController extends Notifier<bool> {
  static const key = 'ui.goalsLayout';

  @override
  bool build() {
    try {
      return ref.read(deviceStoreProvider).getBool(DeviceKeys.goalsLayout) ??
          false;
    } on Object {
      // Without the phone's store, such as a goal row shown on its own, the
      // layout is the usual one.
      return false;
    }
  }

  /// Fetches the setting from the server.
  Future<void> sync() async {
    await _save(await ref.read(apiProvider).settings.getSettings());
  }

  /// Turns the layout on or off for the account.
  Future<void> set(bool on) async {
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
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.goalsLayout, on);
    state = on;
  }
}
