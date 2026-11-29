import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:local_auth/local_auth.dart';

/// The phone's own biometric or screen-lock check, behind a small interface so
/// tests can stand in for it.
class DeviceAuth {
  DeviceAuth(this._auth);

  final LocalAuthentication _auth;

  /// False when the phone has no fingerprint, face or screen lock to check.
  Future<bool> isAvailable() => _auth.isDeviceSupported();

  /// Shows the system prompt. True if the person proved it's them.
  Future<bool> authenticate(String reason) async {
    try {
      return await _auth.authenticate(
        localizedReason: reason,
        persistAcrossBackgrounding: true,
      );
    } on LocalAuthException {
      // Cancelled, timed out, locked out after too many tries, and so on.
      // The lock screen stays up and offers to try again.
      return false;
    }
  }
}

final deviceAuthProvider = Provider<DeviceAuth>(
  (ref) => DeviceAuth(LocalAuthentication()),
);
