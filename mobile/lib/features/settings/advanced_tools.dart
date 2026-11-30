import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/device_store.dart';

/// Whether the owner's tools show (app review, recommendation 6): calculation
/// settings, what the AI costs, the Health Connect probe, the testing tools,
/// and the model names and timings in Connection health. Off by default, so
/// someone who isn't checking how Relentless works never meets them. Turned
/// on in Settings → Advanced, and remembered on this phone.
final advancedToolsProvider = NotifierProvider<AdvancedTools, bool>(
  AdvancedTools.new,
);

class AdvancedTools extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.advancedTools) ?? false;

  Future<void> set(bool on) async {
    state = on;
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.advancedTools, on);
  }
}
