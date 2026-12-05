import 'package:flutter/foundation.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:shared_preferences/shared_preferences.dart';

import 'device_store.dart';

/// The phone's secure storage for tokens and keys (SPEC §8.2, §9.3): the
/// Android Keystore, or the iPhone's Keychain.
///
/// On iPhone the items are readable after the phone's first unlock, so
/// background sync can sign in while the phone is locked, and only on this
/// device: never in iCloud Keychain or a backup restored to another phone
/// (FR-IOS-09).
const secureStorage = FlutterSecureStorage(
  iOptions: IOSOptions(
    accessibility: KeychainAccessibility.first_unlock_this_device,
  ),
);

/// Clears what an earlier install left in the Keychain, on the first start of
/// this install (FR-IOS-09). iOS keeps Keychain items when an app is deleted,
/// so without this a reinstall would start signed in. Android deletes them
/// with the app, so there's nothing to do there.
Future<void> clearKeychainOnFirstStart(
  SharedPreferencesWithCache store, {
  FlutterSecureStorage storage = secureStorage,
  TargetPlatform? platform,
}) async {
  if ((platform ?? defaultTargetPlatform) != TargetPlatform.iOS) return;
  if (store.getBool(DeviceKeys.installStarted) ?? false) return;
  await storage.deleteAll();
  await store.setBool(DeviceKeys.installStarted, true);
}
