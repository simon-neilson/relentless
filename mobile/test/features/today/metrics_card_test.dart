import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show Scrollable, ValueKey;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/today/edit_today_screen.dart';
import 'package:relentless/features/today/metric_tiles.dart';
import 'package:relentless/features/trends/metric_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Today's Metrics card and choosing its tiles (FR-TRD-09), with made-up
/// figures.
void main() {
  final monday = DateTime(2026, 6, 15, 10);

  Future<FakeBackend> pumpToday(
    WidgetTester tester, {
    List<String>? metrics,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    var saved = metrics;
    backend.handlers['GET /api/v1/goals'] = (_) =>
        FakeBackend.json(200, {'date': '2026-06-15', 'goals': <Object?>[]});
    backend.handlers['GET /api/v1/today/layout'] = (_) => FakeBackend.json(
      200,
      {'cards': <Object?>[], 'metrics': saved ?? defaultTodayMetrics},
    );
    backend.handlers['PUT /api/v1/today/layout'] = (request) {
      final body = request.body! as Map;
      saved = [for (final m in body['metrics'] as List) '$m'];
      return FakeBackend.json(200, body);
    };
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    return backend;
  }

  Future<void> showCard(WidgetTester tester) async {
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('metricsCard')),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await Scrollable.ensureVisible(
      tester.element(find.byKey(const ValueKey('metricsCard'))),
      alignment: 0.3,
    );
    await tester.pump();
  }

  List<String> lastSaved(FakeBackend backend) => [
    for (final m
        in (backend.sentTo('PUT /api/v1/today/layout').last.body!
                as Map)['metrics']
            as List)
      '$m',
  ];

  testWidgets('shows the tiles you chose, in order, with their notes', (
    tester,
  ) async {
    await pumpToday(
      tester,
      metrics: ['sleep.duration', 'intake.protein', 'measurement.hip'],
    );
    await showCard(tester);

    expect(find.text('7 h 15 m'), findsOneWidget);
    expect(find.text('7-day avg 7 h 0 m'), findsOneWidget);
    expect(find.text('190 g', findRichText: true), findsOneWidget);
    expect(find.text('7-day avg 172'), findsOneWidget);
    expect(find.text('101.2 cm', findRichText: true), findsOneWidget);
    expect(find.text('trend 101.0'), findsOneWidget);
    expect(find.byKey(const ValueKey('tile-measurement.weight')), findsNothing);
    final sleep = tester.getTopLeft(
      find.byKey(const ValueKey('tile-sleep.duration')),
    );
    final protein = tester.getTopLeft(
      find.byKey(const ValueKey('tile-intake.protein')),
    );
    expect(sleep.dx, lessThan(protein.dx));

    // A tile that isn't a measurement or steps opens its chart.
    await tester.tap(find.byKey(const ValueKey('tile-sleep.duration')));
    await tester.settle();
    expect(find.byType(MetricScreen), findsOneWidget);
  });

  testWidgets('movement and meals tiles show in their own forms', (
    tester,
  ) async {
    await pumpToday(
      tester,
      metrics: [
        'activity.activeMinutes',
        'runs.distanceKm',
        'runs.paceMinPerKm',
        'meals.count',
      ],
    );
    await showCard(tester);

    // Active minutes against the week's 150 (FR-ACT-06): 18 a day is 126.
    expect(find.text('45 min', findRichText: true), findsOneWidget);
    expect(find.text('126 of 150 a week'), findsOneWidget);
    // A distance to one decimal place, and a pace in minutes and seconds.
    expect(find.text('5.4 km', findRichText: true), findsOneWidget);
    expect(find.text('5:42 /km', findRichText: true), findsOneWidget);
    // Meals (FR-GOAL-12).
    expect(find.text('2 meals', findRichText: true), findsOneWidget);
    // Let the cards scrolled into view finish loading.
    await tester.pumpAndSettle();
  });

  testWidgets('with no tiles the card is not shown', (tester) async {
    await pumpToday(tester, metrics: const []);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('editToday')),
      300,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.byKey(const ValueKey('metricsCard')), findsNothing);
  });

  testWidgets('the edit button opens Edit Today, where tiles are removed and '
      'added', (tester) async {
    final backend = await pumpToday(tester);
    await showCard(tester);
    await tester.tap(find.byKey(const ValueKey('editMetrics')));
    await tester.settle();
    expect(find.byType(EditTodayScreen), findsOneWidget);
    expect(
      find.byKey(const ValueKey('editMetric-heart.resting')),
      findsOneWidget,
    );

    await tester.tap(
      find.byKey(const ValueKey('removeMetric-measurement.waist')),
    );
    await tester.settle();
    expect(lastSaved(backend), [
      'measurement.weight',
      'activity.steps',
      'sleep.duration',
      'heart.resting',
    ]);

    await tester.ensureVisible(find.byKey(const ValueKey('addMetric')));
    await tester.pump();
    await tester.tap(find.byKey(const ValueKey('addMetric')));
    await tester.settle();
    // Those on the card already aren't offered; those with no data lately
    // come last, under No recent data.
    expect(
      find.byKey(const ValueKey('pickMetric-activity.steps')),
      findsNothing,
    );
    expect(
      find.byKey(const ValueKey('pickMetric-measurement.waist')),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('addMetricList')), findsOneWidget);
    await tester.dragUntilVisible(
      find.byKey(const ValueKey('pickMetric-heart.avg')),
      find.byKey(const ValueKey('addMetricList')),
      const Offset(0, -200),
    );
    await tester.pump();
    expect(find.text('Nothing in the last 30 days yet'), findsOneWidget);
    // Heart rate's lowest has data, so it comes before the average, which
    // has none.
    final quiet = tester.getTopLeft(
      find.byKey(const ValueKey('pickMetric-heart.min')),
    );
    final heart = tester.getTopLeft(
      find.byKey(const ValueKey('pickMetric-heart.avg')),
    );
    expect(heart.dy, greaterThan(quiet.dy));

    await tester.tap(find.byKey(const ValueKey('pickMetric-heart.avg')));
    await tester.settle();
    expect(lastSaved(backend).last, 'heart.avg');
    expect(find.byKey(const ValueKey('editMetric-heart.avg')), findsOneWidget);
  });
}
