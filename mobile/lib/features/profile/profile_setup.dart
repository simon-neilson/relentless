import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_store.dart';

/// The signed-in user's profile as the server has it.
///
/// Riverpod would retry a failure by itself for about 40 seconds, showing a
/// spinner all the while. The screen has a Try again button instead.
final profileProvider = FutureProvider.autoDispose<ProfileResponse>(
  (ref) => ref.watch(apiProvider).me.getMe(),
  retry: (_, _) => null,
);

/// Whether the Quick profile step of onboarding is behind the signed-in user
/// (FR-ACC-04, SPEC §7.4 step 5). Until it is, the app shows only that screen.
///
/// It's behind them once they save it or skip it on this phone, or once the
/// server already has their date of birth, sex and height. Skipping is
/// remembered on the phone only, so signing in again asks once more.
final profileSetupDoneProvider = NotifierProvider<ProfileSetupDone, bool>(
  ProfileSetupDone.new,
);

class ProfileSetupDone extends Notifier<bool> {
  @override
  bool build() =>
      ref.read(deviceStoreProvider).getBool(DeviceKeys.profileSetupDone) ??
      false;

  /// Asks the server. A profile that's still missing something changes
  /// nothing, so a skip on this phone stands.
  Future<void> refresh() async {
    final profile = await ref.read(apiProvider).me.getMe();
    final complete =
        profile.dob != null && profile.sex != null && profile.heightCm != null;
    if (complete) await markDone();
  }

  /// Saved or skipped: the app moves on.
  Future<void> markDone() async {
    await ref
        .read(deviceStoreProvider)
        .setBool(DeviceKeys.profileSetupDone, true);
    state = true;
  }

  /// On sign-out: the next person to sign in starts from their own profile.
  Future<void> forget() async {
    await ref.read(deviceStoreProvider).remove(DeviceKeys.profileSetupDone);
    state = false;
  }
}
