import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';
import 'package:relentless/routing/app_routes.dart';

import '../helpers/app_harness.dart';

/// Screens as they look on a phone. To update after an intended change:
///
///   flutter test --update-goldens test/goldens
void main() {
  testWidgets('splash, fully drawn', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(startup: Completer<String>().future);
    await tester.pump(const Duration(milliseconds: 1750));

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/splash.png'),
    );
  });

  testWidgets('today tab', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(destination: AppRoutes.today);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/today.png'),
    );
  });
}
