import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:material_ui/material_ui.dart' show Scrollable;
import 'package:relentless/features/stats/show_working.dart';
import 'package:relentless/features/trends/estimate_screen.dart';
import 'package:relentless/features/trends/trends_screen.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';

/// Estimates from measurements in Trends (FR-MEAS-06 to FR-MEAS-08), with
/// made-up figures.
void main() {
  Future<void> openTrends(WidgetTester tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Trends, tab 4 of 5'));
    await tester.settle();
  }

  Future<void> openEstimate(WidgetTester tester, String key) async {
    await openTrends(tester);
    GoRouter.of(tester.element(find.byType(TrendsScreen)))
        .go(AppRoutes.trendsEstimate(key));
    await tester.settle();
  }

  testWidgets('Trends lists the estimates, with or without a value', (
    tester,
  ) async {
    await openTrends(tester);
    await tester.scrollUntilVisible(
      find.text('Waist to height'),
      300,
      scrollable: find.byType(Scrollable).first,
    );

    expect(find.text('ESTIMATES'), findsOneWidget);
    expect(find.text('Visceral fat'), findsOneWidget);
    expect(find.text('150 cm²'), findsOneWidget);
    expect(find.text('Not yet'), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets('an estimate shows its range, what moved it and the muscle '
      'caution, labelled as an estimate', (tester) async {
    await openEstimate(tester, 'visceralFat');

    expect(find.byType(EstimateScreen), findsOneWidget);
    expect(find.text('Estimated'), findsWidgets);
    expect(
      find.textContaining('likely 37 to 263', findRichText: true),
      findsOneWidget,
    );
    expect(
      find.text('From waist at midpoint and upper thigh on 28 Nov'),
      findsOneWidget,
    );
    expect(find.text('Mostly your waist at midpoint: −5.0 cm'), findsOneWidget);
    expect(find.text('0.54'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Part of the fall may be muscle.'),
      300,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('Part of the fall may be muscle.'), findsOneWidget);

    await tester.scrollUntilVisible(
      find.text('Show the working'),
      -300,
      scrollable: find.byType(Scrollable).last,
    );
    await tester.tap(find.text('Show the working'));
    await tester.settle();
    expect(find.byType(WorkingPanel), findsOneWidget);
  });

  testWidgets('with no estimate yet, it says what to measure and where', (
    tester,
  ) async {
    await openEstimate(tester, 'waistToHeight');

    expect(find.text('TO GET AN ESTIMATE'), findsOneWidget);
    expect(find.text('Waist at midpoint'), findsOneWidget);
    expect(
      find.textContaining('midway between the lowest rib'),
      findsOneWidget,
    );
    expect(find.text('Add to your profile: your height.'), findsOneWidget);
    expect(find.text('Log measurements'), findsOneWidget);
  });
}
