import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';
import 'package:relentless/routing/app_routes.dart';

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
    await tester.pumpApp(destination: AppRoutes.today);
    await tester.skipSplash();

    await expectLater(
      find.byType(RelentlessApp),
      matchesGoldenFile('images/today.png'),
    );
  });
}
