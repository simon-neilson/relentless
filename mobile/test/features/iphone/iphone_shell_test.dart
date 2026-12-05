import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shared_preferences/shared_preferences.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/core/secure_storage.dart';
import 'package:relentless/features/health_connect/device_hub.dart';
import 'package:relentless/features/iphone/ios_preview.dart';
import 'package:relentless/features/settings/structure/settings_places.dart';
import 'package:relentless/features/today/getting_started_card.dart';
import 'package:relentless/l10n/app_localizations_en.dart';
import 'package:relentless/theme/app_theme.dart';

import '../../helpers/app_harness.dart';

/// The iPhone app's shell (SPEC §4.20, DESIGN IPHONE.md §7 slice 1): what
/// differs on an iPhone, with Android left as it was.
void main() {
  tearDown(() => debugDefaultTargetPlatformOverride = null);

  group('Keychain left by an earlier install (FR-IOS-09)', () {
    test('is cleared on the first start on iPhone, and only then', () async {
      final store = await phoneStorage();
      await clearKeychainOnFirstStart(store, platform: TargetPlatform.iOS);
      expect(await secureStorage.read(key: 'auth.tokens'), isNull);
      expect(store.getBool(DeviceKeys.installStarted), isTrue);

      await secureStorage.write(key: 'auth.tokens', value: 'signed in since');
      await clearKeychainOnFirstStart(store, platform: TargetPlatform.iOS);
      expect(await secureStorage.read(key: 'auth.tokens'), 'signed in since');
    });

    test('is left alone on Android, which deletes it with the app', () async {
      final store = await phoneStorage();
      await clearKeychainOnFirstStart(store, platform: TargetPlatform.android);
      expect(await secureStorage.read(key: 'auth.tokens'), isNotNull);
      expect(store.getBool(DeviceKeys.installStarted), isNull);
    });

    test('is kept on this device only, readable after first unlock', () {
      final options = secureStorage.iOptions.toMap();
      expect(
        options['accessibility'],
        KeychainAccessibility.first_unlock_this_device.name,
      );
      expect(options['synchronizable'], 'false');
    });
  });

  group('the health hub', () {
    ProviderContainer container(SharedPreferencesWithCache store) =>
        ProviderContainer(
          overrides: [deviceStoreProvider.overrideWithValue(store)],
        );

    test('is Health Connect on Android and none yet on iPhone', () async {
      final store = await phoneStorage();
      debugDefaultTargetPlatformOverride = TargetPlatform.android;
      expect(container(store).read(deviceHubProvider), DeviceHub.healthConnect);
      debugDefaultTargetPlatformOverride = TargetPlatform.iOS;
      expect(container(store).read(deviceHubProvider), isNull);
    });

    test('hides Health Connect and its probe in Settings on iPhone', () {
      final places = {for (final p in settingPlaces) p.anchor: p};
      const iPhone = SettingsReach(advanced: true, healthConnect: false);
      const android = SettingsReach(advanced: true);
      for (final anchor in ['healthConnect', 'hcProbe']) {
        expect(places[anchor]!.hiddenFor(iPhone), isTrue, reason: anchor);
        expect(places[anchor]!.hiddenFor(android), isFalse, reason: anchor);
      }
    });

    test("leaves devices out of Getting started where there's no hub", () {
      final l10n = AppLocalizationsEn();
      List<String> titles({required bool devices}) => [
        for (final step in gettingStartedSteps(
          l10n,
          connected: false,
          devices: devices,
          sections: const [],
          logged: false,
        ))
          step.title,
      ];
      expect(titles(devices: true), contains(l10n.startedDevices));
      expect(titles(devices: false), isNot(contains(l10n.startedDevices)));
    });
  });

  group('iPhone preview (ios.preview)', () {
    test('is never on on Android, whatever the phone has kept', () async {
      final store = await phoneStorage();
      await store.setBool(DeviceKeys.iosPreview, true);
      debugDefaultTargetPlatformOverride = TargetPlatform.android;
      final android = ProviderContainer(
        overrides: [deviceStoreProvider.overrideWithValue(store)],
      );
      expect(android.read(iosPreviewProvider), isFalse);
      debugDefaultTargetPlatformOverride = TargetPlatform.iOS;
      final iPhone = ProviderContainer(
        overrides: [deviceStoreProvider.overrideWithValue(store)],
      );
      expect(iPhone.read(iosPreviewProvider), isTrue);
    });
  });

  test('pushed screens swipe back on iPhone, and Android keeps its own', () {
    // By name: the builder comes from a package the app doesn't depend on.
    String builder(TargetPlatform platform) => AppTheme.dark()
        .pageTransitionsTheme
        .builders[platform]
        .runtimeType
        .toString();
    expect(builder(TargetPlatform.iOS), 'CupertinoPageTransitionsBuilder');
    expect(
      builder(TargetPlatform.android),
      isNot('CupertinoPageTransitionsBuilder'),
    );
  });
}
