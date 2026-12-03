import 'package:material_ui/material_ui.dart' show ListTile, Scrollable;
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/stats/show_working.dart';
import 'package:relentless/features/trends/body_energy_chart.dart';
import 'package:relentless/features/trends/metric_screen.dart';

import '../../helpers/app_harness.dart';

/// Trends (FR-TRD-02 to FR-TRD-05), laid out like the design canvas, with made-up figures.
void main() {
  Future<void> openTrends(WidgetTester tester) async {
    tester.usePhoneScreen();
    await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Trends, tab 4 of 5'));
    await tester.settle();
  }

  testWidgets('the body and energy chart comes first, with its headlines', (
    tester,
  ) async {
    await openTrends(tester);

    expect(find.text('Body and energy'), findsOneWidget);
    expect(find.byType(BodyEnergyChart), findsOneWidget);
    expect(find.text('84.6 kg', findRichText: true), findsOneWidget);
    expect(find.text('−7.4 since 13 Dec'), findsOneWidget);
    expect(find.text('89.7 cm', findRichText: true), findsOneWidget);
    expect(find.textContaining('Food logged on 71% of days'), findsOneWidget);
    expect(find.textContaining('◆ filled in later'), findsOneWidget);
    // The few words under resting burn are the server's, the same as on its
    // Show the working sheet.
    expect(find.text('Rough estimate'), findsOneWidget);
  });

  testWidgets('the chart starts with weight, and every line can be toggled', (
    tester,
  ) async {
    await openTrends(tester);
    BodyEnergyChart chart() =>
        tester.widget<BodyEnergyChart>(find.byType(BodyEnergyChart));
    // Weight and its goal first (app review, recommendation 16).
    expect(chart().lines, {ChartLine.weight});

    await tester.tap(find.bySemanticsLabel('Waist'));
    await tester.pump();
    expect(chart().lines, {ChartLine.weight, ChartLine.waist});

    await tester.tap(find.bySemanticsLabel('Waist'));
    await tester.pump();
    expect(chart().lines, {ChartLine.weight});
  });

  testWidgets('choosing a period asks for that window', (tester) async {
    tester.usePhoneScreen();
    final backend = await tester.pumpApp();
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Trends, tab 4 of 5'));
    await tester.settle();

    await tester.tap(find.text('30D'));
    await tester.settle();

    final windows = backend
        .sentTo('GET /api/v1/trends/body-energy')
        .map((r) => r.options.queryParameters['window']);
    expect(windows, containsAllInOrder(['all', 'last:30']));
    expect(find.text('30 days'), findsNothing);
  });

  testWidgets('the headline figures show their working', (tester) async {
    await openTrends(tester);

    await tester.tap(find.text('Resting burn').last);
    await tester.settle();

    expect(find.byType(WorkingPanel), findsOneWidget);
  });

  testWidgets('more charts open a metric, and unavailable ones say so', (
    tester,
  ) async {
    await openTrends(tester);

    await tester.tapText('Hip');
    expect(find.byType(MetricScreen), findsOneWidget);
    await tester.pageBack();
    await tester.settle();

    await tester.tapText('Sleep');
    expect(find.textContaining('No data from this source yet'), findsOneWidget);
  });

  testWidgets('more charts lists only those with data in the period', (
    tester,
  ) async {
    await openTrends(tester);
    // Hip, a measurement type, comes last.
    await tester.scrollUntilVisible(
      find.text('Hip'),
      300,
      scrollable: find.byType(Scrollable).first,
    );

    expect(
      find.widgetWithText(ListTile, 'Steps', skipOffstage: false),
      findsOneWidget,
    );
    expect(
      find.widgetWithText(ListTile, 'Sleep', skipOffstage: false),
      findsOneWidget,
    );
    expect(
      find.widgetWithText(ListTile, 'Drinking days', skipOffstage: false),
      findsNothing,
    );
    expect(
      find.widgetWithText(ListTile, 'Heart rate', skipOffstage: false),
      findsNothing,
    );
  });
}
