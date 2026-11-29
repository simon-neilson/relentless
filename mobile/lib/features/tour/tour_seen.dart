import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/device_store.dart';

/// Whether the welcome tour has been finished or skipped on this phone
/// (FR-ACC-08). Remembered on the phone only: there's no account yet.
final tourSeenProvider = NotifierProvider<TourSeen, bool>(TourSeen.new);

class TourSeen extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.tourSeen) ?? false;

  Future<void> markSeen() async {
    await ref.read(deviceStoreProvider).setBool(DeviceKeys.tourSeen, true);
    state = true;
  }
}
