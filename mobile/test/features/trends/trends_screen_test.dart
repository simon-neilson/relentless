import 'dart:async';

import 'package:material_ui/material_ui.dart'
    show ListTile, Scrollable, ValueKey;
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/features/trends/trends_screen.dart';
import 'package:relentless/routing/app_routes.dart';
import 'package:relentless/ui/goal_chart.dart';
import 'package:relentless/ui/metric_tile.dart';
import 'package:relentless/features/stats/show_working.dart';
import 'package:relentless/features/trends/body_energy_chart.dart';
import 'package:relentless/features/trends/metric_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Trends (FR-TRD-02 to FR-TRD-05), laid out like the design canvas, with made-up figures.
void main() {
  Future<void> openTrends(WidgetTester tester, {FakeBackend? backend}) async {
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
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

  testWidgets('a smoothed line says it is smoothed, draws as a line and '
      'shows how', (tester) async {
    await openTrends(tester);
    unawaited(
      GoRouter.of(tester.element(find.byType(TrendsScreen)))
          .push(AppRoutes.trendsMetric('weight.trend')),
    );
    await tester.settle();

    expect(find.byType(MetricScreen), findsOneWidget);
    expect(find.text('Latest, smoothed'), findsWidgets);
    expect(find.text('Latest trend'), findsNothing);
    expect(
      find.byKey(const ValueKey('metricSmoothedExplained')),
      findsOneWidget,
    );
    expect(tester.widget<GoalChart>(find.byType(GoalChart)).bars, isFalse);

    // The readings card sits between the chart and the tiles.
    expect(find.byKey(const ValueKey('readingsCard')), findsOneWidget);
    final tile = find.descendant(
      of: find.byType(MetricTile),
      matching: find.text('Latest, smoothed'),
    );
    await tester.scrollUntilVisible(tile, 200);
    await tester.tap(tile);
    await tester.settle();
    expect(find.byType(WorkingPanel), findsOneWidget);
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

  testWidgets('a chart with no source goes under Past data, a late one gets '
      'the (!), and its page says where it comes from (FR-MET-01, FR-MET-03)', (
    tester,
  ) async {
    final backend = FakeBackend();
    backend.stats.metricStates.addAll({
      'sleep.duration': {'state': 'NO_SOURCE', 'cause': 'GONE'},
      'activity.steps': {
        'label': 'Steps',
        'state': 'LATE',
        'cause': 'STOPPED',
        'lastOn': '2026-06-12',
        'lastDevice': 'Pixel Watch 3',
        'types': [
          {'key': 'steps', 'health': 'STALE', 'ignored': false},
        ],
        'logged': false,
      },
    });
    await openTrends(tester, backend: backend);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('pastData')),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.byKey(const ValueKey('chart-sleep.duration')), findsNothing);
    expect(
      find.byKey(const ValueKey('late-activity.steps'), skipOffstage: false),
      findsOneWidget,
    );
    await Scrollable.ensureVisible(
      tester.element(find.byKey(const ValueKey('pastData'))),
      alignment: 0.5,
    );
    await tester.pump();
    await tester.tap(find.byKey(const ValueKey('pastData')));
    await tester.settle();
    expect(
      find.byKey(const ValueKey('chart-sleep.duration'), skipOffstage: false),
      findsOneWidget,
    );

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('chart-activity.steps')),
      -300,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.text('Steps').last);
    await tester.settle();
    expect(find.byType(MetricScreen), findsOneWidget);
    expect(
      find.text(
        'Nothing new for Steps since 12 Jun. It last came from Pixel '
        'Watch 3.',
      ),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('metricLate')), findsOneWidget);
  });
}
