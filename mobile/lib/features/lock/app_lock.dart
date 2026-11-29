import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../auth/session.dart';
import 'app_lock_settings.dart';
import 'device_auth.dart';

/// Whether the app is locked behind the phone's biometrics (FR-ACC-07).
///
/// It locks on a cold start, and when the app comes back after being out of
/// sight for longer than the user's timeout. Only when someone is signed in,
/// the lock is on, and the phone has a biometric or screen lock to check.
final appLockProvider = NotifierProvider<AppLockController, bool>(
  AppLockController.new,
);

class AppLockController extends Notifier<bool> {
  DateTime? _hiddenAt;

  @override
  bool build() {
    final listener = AppLifecycleListener(
      onHide: () => _hiddenAt = DateTime.now(),
      onShow: _cameBack,
    );
    ref.onDispose(listener.dispose);
    return false;
  }

  /// Locks, if the lock applies right now.
  Future<void> lockIfEnabled() async {
    final signedIn = ref.read(sessionProvider) == SessionStatus.signedIn;
    if (!signedIn || !ref.read(appLockSettingsProvider).enabled) return;
    if (!await ref.read(deviceAuthProvider).isAvailable()) return;
    state = true;
  }

  /// Shows the system prompt, and unlocks if it succeeds.
  Future<bool> unlock(String reason) async {
    final unlocked = await ref.read(deviceAuthProvider).authenticate(reason);
    if (unlocked) state = false;
    return unlocked;
  }

  /// Drops the lock without a check. For signing out.
  void release() => state = false;

  void _cameBack() {
    final hiddenAt = _hiddenAt;
    _hiddenAt = null;
    if (hiddenAt == null) return;
    final timeout = Duration(
      minutes: ref.read(appLockSettingsProvider).timeoutMinutes,
    );
    if (DateTime.now().difference(hiddenAt) >= timeout) {
      lockIfEnabled().ignore();
    }
  }
}
