import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/device_store.dart';
import '../today/getting_started_card.dart';
import '../health_connect/device_hub.dart';

/// The last steps of onboarding (SPEC §7.4), after the Quick profile: what
/// you do (FR-TRN-46), connect your devices, then build your coach
/// (FR-ACC-05; app review, recommendation 9).
enum SetupStep { kinds, devices, coach }

/// Which of the last onboarding steps is next on this phone, or null once
/// they're behind the user. Only someone who has just been through the Quick
/// profile is sent through them, so people who finished onboarding before
/// these steps existed aren't.
final setupStepProvider = NotifierProvider<SetupStepController, SetupStep?>(
  SetupStepController.new,
);

class SetupStepController extends Notifier<SetupStep?> {
  @override
  SetupStep? build() =>
      switch (ref.read(deviceStoreProvider).getString(DeviceKeys.setupStep)) {
        'kinds' => SetupStep.kinds,
        'devices' => SetupStep.devices,
        'coach' => SetupStep.coach,
        _ => null,
      };

  /// The Quick profile is done: what you do is next, and Today's Getting
  /// started card shows until everything's set up.
  Future<void> start() async {
    await ref.read(gettingStartedProvider.notifier).begin();
    await _set(SetupStep.kinds);
  }

  /// What you do is chosen, or none for now: connecting devices is next, on
  /// a phone with a health hub. An iPhone has none yet, so it goes straight
  /// to building the coach.
  Future<void> kindsDone() => _set(
    ref.read(deviceHubProvider) == null ? SetupStep.coach : SetupStep.devices,
  );

  /// Devices connected or skipped: building the coach is next.
  Future<void> devicesDone() => _set(SetupStep.coach);

  /// Onboarding is over.
  Future<void> finish() => _set(null);

  /// On sign-out: the next person to sign in starts afresh.
  Future<void> forget() => _set(null);

  Future<void> _set(SetupStep? step) async {
    final store = ref.read(deviceStoreProvider);
    if (step == null) {
      await store.remove(DeviceKeys.setupStep);
    } else {
      await store.setString(DeviceKeys.setupStep, step.name);
    }
    state = step;
  }
}
