import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/calculations/calculations_screen.dart';
import 'package:relentless/features/trends/body_energy_chart.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Advanced → Calculations (FR-ENG-01, FR-ENG-02, FR-ENG-04).
void main() {
  Future<FakeBackend> openCalculations(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = await tester.pumpApp(advancedTools: true);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tapText('Help & advanced');
    await tester.tapText('Calculations');
    expect(find.byType(CalculationsScreen), findsOneWidget);
    return backend;
  }

  testWidgets('every engine setting is listed with its description', (
    tester,
  ) async {
    await openCalculations(tester);

    expect(
      find.text('Coverage needed to fully trust the observed value'),
      findsOneWidget,
    );
    expect(find.text('bmr.minCoverage · default 0.7'), findsOneWidget);
    expect(find.text('bmr.startKcal · default not set'), findsOneWidget);
    expect(find.text('2200'), findsOneWidget);
  });

  testWidgets('a change is previewed side by side, then saved with a name', (
    tester,
  ) async {
    final backend = await openCalculations(tester);

    await tester.tap(
      find.text('Coverage needed to fully trust the observed value'),
    );
    await tester.settle();
    await tester.enterText(find.byType(TextField), '0');
    await tester.tap(find.text('Done'));
    await tester.settle();
    expect(find.text('0'), findsOneWidget);

    await tester.tapText('Preview the change');
    expect(find.byType(BodyEnergyChart), findsNWidgets(2));
    expect(find.text('NOW'), findsOneWidget);
    expect(find.text('WITH YOUR CHANGES'), findsOneWidget);
    expect(find.text('1,137'), findsOneWidget);
    final preview = backend.sentTo('POST /api/v1/calc-profiles/preview').single;
    expect((preview.body! as Map)['changes'], {'bmr.minCoverage': 0});

    await tester.tapText('Save');
    await tester.enterText(find.byType(TextField), 'Trust sparse data');
    await tester.tap(find.widgetWithText(TextButton, 'Save'));
    await tester.settle();

    final saved = backend.sentTo('POST /api/v1/calc-profiles').single;
    expect(saved.body, {
      'changes': {'bmr.minCoverage': 0},
      'label': 'Trust sparse data',
    });
    expect(find.textContaining('Saved.'), findsOneWidget);
  });

  testWidgets('out-of-range values are refused', (tester) async {
    await openCalculations(tester);

    await tester.tap(
      find.text('Coverage needed to fully trust the observed value'),
    );
    await tester.settle();
    await tester.enterText(find.byType(TextField), '3');
    await tester.tap(find.text('Done'));
    await tester.settle();

    expect(find.text('From 0 to 1'), findsWidgets);
    expect(find.byType(AlertDialog), findsOneWidget);
  });

  testWidgets('an earlier set can be brought back', (tester) async {
    final backend = await openCalculations(tester);

    await tester.tapText('Switch back');
    await tester.tap(find.widgetWithText(TextButton, 'Switch back').last);
    await tester.settle();

    expect(
      backend.sentTo(
        'POST /api/v1/calc-profiles/c0000000-0000-4000-8000-000000000002/apply',
      ),
      hasLength(1),
    );
  });
}
