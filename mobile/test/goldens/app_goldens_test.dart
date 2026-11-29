import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';

import '../helpers/app_harness.dart';
import '../helpers/goldens.dart';

/// Screens as they look on a phone, rendered on Linux. After an intended
/// change, CI renders new ones: see README.md, "Tests and checks".
void main() {
  testWidgets('splash, fully drawn', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(startup: Completer<String>().future);
    await tester.pump(const Duration(milliseconds: 1750));

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/splash.png'),
    );
  });

  testWidgets('today tab', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp();
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/today.png'),
    );
  });

  testWidgets('welcome tour, first step', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(tourSeen: false, signedIn: false);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/tour_welcome.png'),
    );
  });

  testWidgets('welcome tour, last step', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(tourSeen: false, signedIn: false);
    await tester.skipSplash();
    await tester.tap(find.text('Next'));
    await tester.settle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/tour_privacy.png'),
    );
  });

  testWidgets('sign-in', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(signedIn: false);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/sign_in.png'),
    );
  });

  testWidgets('consent', skip: skipGoldens, (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(consentsComplete: false);
    await tester.skipSplash();
    await tester.tap(find.text('Terms of use'));
    await tester.settle();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/consent.png'),
    );
  });
}
