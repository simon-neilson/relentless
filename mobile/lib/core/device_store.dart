import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shared_preferences/shared_preferences.dart';

/// Small, non-secret facts the app keeps on the phone, with their keys in one
/// place. Tokens are not here: they go in secure storage (`TokenStore`).
abstract final class DeviceKeys {
  /// The welcome tour was finished or skipped on this phone (FR-ACC-08).
  static const tourSeen = 'tour.seen';

  /// The signed-in user has every consent at its current version (FR-ACC-03).
  static const consentsComplete = 'consents.complete';

  /// The Quick profile step is behind the signed-in user: saved, skipped, or
  /// already on the server (FR-ACC-04).
  static const profileSetupDone = 'profile.setupDone';

  /// Copies of the user's app-lock settings, so the lock works offline and
  /// before the API answers (FR-ACC-07).
  static const appLockEnabled = 'appLock.enabled';
  static const appLockTimeoutMinutes = 'appLock.timeoutMinutes';

  /// The training session under way, as last seen, and the changes to it
  /// still to reach the server, so a session keeps going offline (FR-TRN-15).
  static const trainingSession = 'training.session';
  static const trainingOutbox = 'training.outbox';

  static const all = {
    tourSeen,
    consentsComplete,
    profileSetupDone,
    appLockEnabled,
    appLockTimeoutMinutes,
    trainingSession,
    trainingOutbox,
  };
}

/// Loaded in `main()` before the app starts, then read synchronously.
final deviceStoreProvider = Provider<SharedPreferencesWithCache>(
  (ref) => throw UnimplementedError('Overridden in main()'),
);

Future<SharedPreferencesWithCache> openDeviceStore() =>
    SharedPreferencesWithCache.create(
      cacheOptions: const SharedPreferencesWithCacheOptions(
        allowList: DeviceKeys.all,
      ),
    );
