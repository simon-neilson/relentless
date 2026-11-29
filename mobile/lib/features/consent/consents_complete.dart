import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../core/device_store.dart';

/// Whether the signed-in user has given every consent at its current version
/// (FR-ACC-03). Until they have, the app shows only the consent screen.
///
/// Kept on the phone too, so start-up can decide where to go without waiting
/// for the network.
final consentsCompleteProvider = NotifierProvider<ConsentsComplete, bool>(
  ConsentsComplete.new,
);

class ConsentsComplete extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.consentsComplete) ??
      false;

  /// Asks the server.
  Future<void> refresh() async {
    final consents = await ref.read(apiProvider).consents.getMeConsents();
    await set(complete: consents.complete ?? false);
  }

  Future<void> set({required bool complete}) async {
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.consentsComplete, complete);
    state = complete;
  }

  /// On sign-out: the next person to sign in starts from their own answers.
  Future<void> forget() async {
    await ref.read(deviceStoreProvider).remove(DeviceKeys.consentsComplete);
    state = false;
  }
}
