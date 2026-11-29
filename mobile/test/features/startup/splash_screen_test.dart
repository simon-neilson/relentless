import 'dart:async';

import 'package:flutter/widgets.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/shell/app_shell.dart';
import 'package:relentless/features/startup/splash_screen.dart';
import 'package:relentless/routing/app_routes.dart';
import 'package:relentless/theme/tokens.g.dart';
import 'package:relentless/ui/brand_mark.dart';

import '../../helpers/app_harness.dart';

void main() {
  testWidgets('shows the mark and wordmark on a cold start', (tester) async {
    await tester.pumpApp();

    expect(find.byType(SplashScreen), findsOneWidget);
    expect(find.byType(BrandMark), findsOneWidget);
    expect(find.text('RELENTLESS'), findsOneWidget);
    await tester.pumpAndSettle();
  });

  testWidgets('starts where the system splash left off', (tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp(startup: Completer<String>().future);

    // The system splash shows the mark in the ring's track at the centre of
    // the screen (ic_splash.xml). The first frame has to match it: the mark at
    // full strength in the same place, and none of the ring drawn yet.
    final screen = tester.getCenter(find.byType(SplashScreen));
    expect(tester.getCenter(find.byType(BrandRing)), screen);
    expect(tester.getCenter(find.byType(BrandMark)), screen);
    expect(tester.widget<BrandRing>(find.byType(BrandRing)).progress, 0);
    expect(
      find.ancestor(
        of: find.byType(BrandMark),
        matching: find.byWidgetPredicate(
          (widget) => widget is Opacity || widget is Transform,
        ),
      ),
      findsNothing,
    );
    // The sizes ic_splash.xml is drawn at.
    expect(tester.getSize(find.byType(BrandRing)), const Size.square(132));
    expect(tester.getSize(find.byType(BrandMark)), const Size.square(56));
  });

  testWidgets('hands over to the app after the animation', (tester) async {
    await tester.pumpApp();

    await tester.pump(); // start-up talks to the fake backend
    await tester.pump(TokenSplash.total - const Duration(milliseconds: 100));
    expect(find.byType(AppShell), findsNothing);

    await tester.pump(const Duration(milliseconds: 100));
    await tester.pumpAndSettle();
    expect(find.byType(SplashScreen), findsNothing);
    expect(find.byType(AppShell), findsOneWidget);
  });

  testWidgets('a tap skips the animation', (tester) async {
    await tester.pumpApp();
    await tester.pump(const Duration(milliseconds: 200));

    await tester.tap(find.byType(SplashScreen));
    await tester.pumpAndSettle();

    expect(find.byType(AppShell), findsOneWidget);
  });

  testWidgets('waits for start-up when it takes longer than the animation', (
    tester,
  ) async {
    final startup = Completer<String>();
    await tester.pumpApp(startup: startup.future);

    await tester.pump(const Duration(seconds: 3));
    expect(find.byType(SplashScreen), findsOneWidget);

    startup.complete(AppRoutes.today);
    await tester.pumpAndSettle();
    expect(find.byType(SplashScreen), findsNothing);
  });

  testWidgets('fades in without movement when reduced motion is on', (
    tester,
  ) async {
    tester.platformDispatcher.accessibilityFeaturesTestValue =
        const FakeAccessibilityFeatures(disableAnimations: true);
    addTearDown(tester.platformDispatcher.clearAccessibilityFeaturesTestValue);

    await tester.pumpApp(startup: Completer<String>().future);
    await tester.pump(const Duration(milliseconds: 50));

    // The ring is already whole, and the wordmark is where it ends up.
    final ring = tester.widget<BrandRing>(find.byType(BrandRing));
    expect(ring.progress, 1);
    final wordmarkMove = tester.widget<Transform>(
      find
          .ancestor(of: find.byType(Wordmark), matching: find.byType(Transform))
          .first,
    );
    expect(wordmarkMove.transform.getTranslation().y, 0);
  });
}
