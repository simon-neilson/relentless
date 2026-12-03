import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// Whether the signed-in account is a shared demo account (FR-ACC-12): a
/// made-up person that everyone who opens it shares. The phone keeps Health
/// Connect out of it and says so on every screen.
final demoAccountProvider = NotifierProvider<DemoAccount, bool>(
  DemoAccount.new,
);

class DemoAccount extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.demoAccount) ?? false;

  Future<void> set(bool demo) async {
    final store = ref.read(deviceStoreProvider);
    if (demo) {
      await store.setBool(DeviceKeys.demoAccount, true);
    } else {
      await store.remove(DeviceKeys.demoAccount);
    }
    state = demo;
  }
}

/// The demo profiles the sign-in screen offers; empty when the server offers
/// none.
final demoProfilesProvider =
    FutureProvider.autoDispose<List<DemoProfileOption>>((ref) async {
      final response = await ref.watch(apiProvider).auth.getAuthDemo();
      return response.enabled == true
          ? response.profiles ?? const []
          : const [];
    });
