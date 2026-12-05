import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';
import '../consent/consents_complete.dart';
import 'people_data.dart';

/// Whether the signed-in account is a manager who uses Relentless only for
/// the people they look after (SPEC FR-SHR-01): no health consents or setup
/// of their own, and the app opens on People.
///
/// Kept on the phone too, like [consentsCompleteProvider], so start-up can
/// decide where to go without waiting for the network.
final managerOnlyProvider = NotifierProvider<ManagerOnly, bool>(
  ManagerOnly.new,
);

class ManagerOnly extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.managerOnly) ?? false;

  /// Asks the server. Anyone who isn't a manager, and everyone while
  /// sharing is off, isn't manager-only.
  Future<void> refresh() async {
    try {
      final profile = await ref.read(apiProvider).people.getMeManager();
      await _keep(profile.managerOnly ?? false);
    } on DioException catch (error) {
      if (error.response?.statusCode != 404) rethrow;
      await _keep(false);
    }
  }

  /// "I'm here for the people I look after" (true), or "Use Relentless for
  /// yourself" (false). Which consents the app needs changes with it, so
  /// they're asked about again.
  Future<void> set(bool managerOnly) async {
    final profile = await ref
        .read(apiProvider)
        .people
        .putMeManagerOnly(body: ManagerOnlyRequest(managerOnly: managerOnly));
    await _keep(profile.managerOnly ?? false);
    ref.invalidate(managerProvider);
    await ref.read(consentsCompleteProvider.notifier).refresh();
  }

  /// On sign-out: the next person to sign in starts from their own answer.
  Future<void> forget() async {
    await ref.read(deviceStoreProvider).remove(DeviceKeys.managerOnly);
    state = false;
  }

  Future<void> _keep(bool managerOnly) async {
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.managerOnly, managerOnly);
    state = managerOnly;
  }
}
