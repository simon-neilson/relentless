import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/features/settings/settings_screen.dart';
import 'package:relentless/features/tour/tour_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';

void main() {
  Future<FakeBackend> openSettings(
    WidgetTester tester, {
    FakeDeviceAuth? deviceAuth,
  }) async {
    final backend = await tester.pumpApp(
      lockEnabled: true,
      deviceAuth: deviceAuth,
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Settings'));
    await tester.pumpAndSettle();
    expect(find.byType(SettingsScreen), findsOneWidget);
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

  testWidgets('signing out revokes the session and forgets the tokens', (
    tester,
  ) async {
    final backend = await openSettings(tester);

    await tester.tap(find.text('Sign out'));
    await tester.pumpAndSettle();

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
      await openSettings(tester);

      await tester.tap(find.text('Take the tour again'));
      await tester.settle();
      expect(find.byType(TourScreen), findsOneWidget);

      await tester.tap(find.text('Next'));
      await tester.settle();
      await tester.tap(find.text('Done'));
      await tester.settle();

      expect(find.byType(SettingsScreen), findsOneWidget);
    },
  );
}
