import 'package:flutter/foundation.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/features/settings/sign_in_methods_screen.dart';
import 'package:relentless/features/train/rest_alerts.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_apple.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_browser.dart';
import '../../helpers/fake_rest_alerts.dart';

/// Signing in on an iPhone (FR-IOS-02): Apple's own sheet above Google, the
/// demo chooser as on Android, and Settings → Sign-in methods on both.
void main() {
  final iPhone = TargetPlatformVariant.only(TargetPlatform.iOS);

  group('the sign-in screen on iPhone', () {
    testWidgets(
      'puts Apple above Google, and signs in through Apple\'s own sheet',
      (tester) async {
        final apple = FakeAppleSignIn();
        final browser = FakeBrowserSignIn();
        final backend = await tester.pumpApp(
          signedIn: false,
          apple: apple,
          browser: browser,
          backend: FakeBackend(appleAvailable: true),
        );
        await tester.skipSplash();
        await tester.pumpAndSettle();

        final appleButton = find.text('Continue with Apple');
        final googleButton = find.text('Continue with Google');
        expect(appleButton, findsOneWidget);
        expect(
          tester.getTopLeft(appleButton).dy,
          lessThan(tester.getTopLeft(googleButton).dy),
        );

        await tester.tap(appleButton);
        await tester.pumpAndSettle();

        expect(apple.shown, 1);
        expect(browser.asked, isEmpty);
        final sent =
            backend.sentTo('POST /api/v1/auth/apple').single.body! as Map;
        expect(sent['identityToken'], FakeAppleSignIn.goodToken);
        expect(sent['nonce'], FakeAppleSignIn.nonce);
        expect(sent['authorizationCode'], 'apple-code');
        expect(sent['timezone'], 'Australia/Sydney');
        expect(find.byType(SignInScreen), findsNothing);
      },
      variant: iPhone,
    );

    testWidgets('offers the demo accounts, as on Android', (tester) async {
      await tester.pumpApp(signedIn: false);
      await tester.skipSplash();

      await tester.tap(find.text('Try a demo, no sign-in needed'));
      await tester.settle();
      expect(find.text('Made-up person'), findsOneWidget);
    }, variant: iPhone);

    testWidgets('hides Apple until the server has it set up', (tester) async {
      await tester.pumpApp(signedIn: false);
      await tester.skipSplash();
      await tester.pumpAndSettle();
      expect(find.text('Continue with Apple'), findsNothing);
    }, variant: iPhone);
  });

  testWidgets('Android never shows the iPhone\'s Apple sheet', (tester) async {
    await tester.pumpApp(
      signedIn: false,
      backend: FakeBackend(appleAvailable: true),
    );
    await tester.skipSplash();
    await tester.pumpAndSettle();
    expect(find.text('Continue with Apple'), findsNothing);
  });

  group('Settings → Sign-in methods', () {
    Future<void> open(WidgetTester tester) async {
      await tester.skipSplash();
      await tester.tap(find.bySemanticsLabel('Profile'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Privacy & security'));
      await tester.pumpAndSettle();
      await tester.scrollUntilVisible(find.text('Sign-in methods'), 200);
      await tester.tap(find.text('Sign-in methods'));
      await tester.pumpAndSettle();
      expect(find.byType(SignInMethodsScreen), findsOneWidget);
    }

    testWidgets('links Microsoft through the browser', (tester) async {
      final browser = FakeBrowserSignIn();
      final backend = await tester.pumpApp(
        browser: browser,
        backend: FakeBackend(microsoftAvailable: true),
        overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
      );
      await open(tester);

      expect(find.text('Google'), findsOneWidget);
      expect(find.text('Apple'), findsNothing);
      expect(find.text('Linked'), findsOneWidget);

      await tester.tap(find.text('Link'));
      await tester.pumpAndSettle();

      final sent =
          backend.sentTo('POST /api/v1/auth/browser/link').single.body! as Map;
      expect(sent['ticket'], FakeBrowserSignIn.goodTicket);
      expect(find.text('Linked'), findsNWidgets(2));
      expect(
        find.text('Microsoft is linked. You can sign in with it now.'),
        findsOneWidget,
      );
    });

    testWidgets('links Apple through Apple\'s own sheet on iPhone', (
      tester,
    ) async {
      final apple = FakeAppleSignIn();
      final backend = await tester.pumpApp(
        apple: apple,
        backend: FakeBackend(appleAvailable: true),
        overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
      );
      await open(tester);

      await tester.tap(find.text('Link'));
      await tester.pumpAndSettle();

      expect(apple.shown, 1);
      final sent =
          backend.sentTo('POST /api/v1/auth/apple/link').single.body! as Map;
      expect(sent['identityToken'], FakeAppleSignIn.goodToken);
      expect(sent['nonce'], FakeAppleSignIn.nonce);
      expect(find.text('Linked'), findsNWidgets(2));
    }, variant: iPhone);
  });
}
