import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../core/device_store.dart';

/// Whether this iPhone shows the iPhone app's half-built parts, such as Apple
/// Health (`ios.preview`, DESIGN IPHONE.md §1). They're built before there's
/// an iPhone to test them on, so they stay off until M10 is finished, and a
/// partial iPhone build never reaches anyone by accident.
///
/// Always false on Android, which it never changes. The phone keeps a copy
/// of the account setting, so it's right before the server answers.
final iosPreviewProvider = NotifierProvider<IosPreviewController, bool>(
  IosPreviewController.new,
);

class IosPreviewController extends Notifier<bool> {
  static const key = 'ios.preview';

  bool get _iPhone => defaultTargetPlatform == TargetPlatform.iOS;

  @override
  bool build() {
    if (!_iPhone) return false;
    try {
      return ref.read(deviceStoreProvider).getBool(DeviceKeys.iosPreview) ??
          false;
    } on Object {
      return false;
    }
  }

  /// Fetches the setting from the server. Nothing to fetch on Android.
  Future<void> sync() async {
    if (!_iPhone) return;
    final response = await ref.read(apiProvider).settings.getSettings();
    final value = response.settings
        ?.where((setting) => setting.key == key)
        .firstOrNull
        ?.value;
    final on = value is bool ? value : state;
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.iosPreview, on);
    state = on;
  }
}
