import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/features/profile/profile_screen.dart';
import 'package:relentless/features/settings/structure/category_screen.dart';
import 'package:relentless/features/tour/tour_screen.dart';
import 'package:relentless/features/train/rest_alerts.dart';
import 'package:relentless/features/train/rest_buzz.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';
import '../../helpers/fake_rest_alerts.dart';

void main() {
  Future<FakeBackend> openSettings(
    WidgetTester tester, {
    FakeDeviceAuth? deviceAuth,
    FakeRestAlerts? alerts,
    SharedPreferencesWithCache? store,
    String? category = 'Privacy & security',
  }) async {
    final backend = await tester.pumpApp(
      lockEnabled: true,
      deviceAuth: deviceAuth,
      store: store,
      overrides: [
        restAlertsProvider.overrideWithValue(alerts ?? FakeRestAlerts()),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    if (category == null) {
      expect(find.byType(ProfileScreen), findsOneWidget);
      return backend;
    }
    await tester.tap(find.text(category));
    await tester.pumpAndSettle();
    expect(find.byType(SettingsCategoryScreen), findsOneWidget);
    return backend;
  }

  testWidgets('turning the app lock off needs the biometric check first', (
    tester,
  ) async {
    final deviceAuth = FakeDeviceAuth();
    final backend = await openSettings(tester, deviceAuth: deviceAuth);

    deviceAuth.succeeds = false;
    await tester.tap(find.text('App lock'));
    await tester.pumpAndSettle();
    expect(backend.sentTo('PATCH /api/v1/settings'), isEmpty);

    deviceAuth.succeeds = true;
    await tester.tap(find.text('App lock'));
    await tester.pumpAndSettle();
    expect(backend.sentTo('PATCH /api/v1/settings').single.body, {
      'appLock.enabled': false,
    });
    expect(find.text('Lock after'), findsNothing);
  });

  testWidgets('the lock timeout is saved to the server', (tester) async {
    final backend = await openSettings(tester);

    await tester.tap(find.text('Lock after'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('5 minutes'));
    await tester.pumpAndSettle();

    expect(backend.sentTo('PATCH /api/v1/settings').single.body, {
      'appLock.timeoutMinutes': 5,
    });
    expect(find.text('5 minutes'), findsOneWidget);
  });

  testWidgets(
    'the rest timer buzz can be turned off, and a pattern felt and chosen '
    '(FR-TRN-10)',
    (tester) async {
      final alerts = FakeRestAlerts();
      final store = await phoneStorage();
      await openSettings(
        tester,
        alerts: alerts,
        store: store,
        category: 'Sessions & training',
      );
      await tester.tapText('Buzz pattern');
      // The sheet starts on the default.
      expect(find.text('Two firm pulses'), findsOneWidget);
      await tester.tap(find.text('Heartbeat'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Long'));
      await tester.pumpAndSettle();
      expect(alerts.previewed, [RestBuzz.heartbeat, RestBuzz.long]);
      expect(store.getString(DeviceKeys.restBuzz), 'long');
      await tester.tapAt(const Offset(10, 10));
      await tester.pumpAndSettle();
      expect(find.text('Long'), findsOneWidget);

      await tester.tapText('Vibrate when rest ends');
      expect(store.getBool(DeviceKeys.restVibrate), false);
      expect(find.text('Buzz pattern'), findsNothing);

      await tester.tapText('Vibrate when rest ends');
      expect(store.getBool(DeviceKeys.restVibrate), true);
      expect(alerts.previewed.last, RestBuzz.long);
    },
  );

  testWidgets('signing out revokes the session and forgets the tokens', (
    tester,
  ) async {
    final backend = await openSettings(tester, category: null);

    await tester.tapText('Sign out');

    expect(find.byType(SignInScreen), findsOneWidget);
    expect(
      (backend.sentTo('POST /api/v1/auth/logout').single.body!
          as Map)['refreshToken'],
      'refresh-0',
    );
    expect(await const FlutterSecureStorage().read(key: 'auth.tokens'), isNull);
  });

  testWidgets(
    'the tour can be replayed, and Done comes back here (FR-ACC-09)',
    (tester) async {
      await openSettings(tester, category: 'Help & advanced');

      await tester.tapText('Take the tour again');
      expect(find.byType(TourScreen), findsOneWidget);

      for (var i = 0; i < 9; i++) {
        await tester.tap(find.text('Next'));
        await tester.settle();
      }
      await tester.tap(find.text('Done'));
      await tester.settle();

      expect(find.byType(SettingsCategoryScreen), findsOneWidget);
    },
  );
}
