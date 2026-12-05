import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart' show ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/goals/week_strip.dart';
import 'package:relentless/features/today/metric_tiles.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Your normal on Today's tiles (FR-TRD-13) and the Goals tab's 7-day strip
/// (FR-GOAL-15), in the Goals layout, with made-up figures.
void main() {
  final heart = <String, Object?>{
    'id': 'goal-rest',
    'sectionId': 'sec-goals',
    'name': 'Calmer heart',
    'kind': 'MEASURED',
    'metric': 'heart.resting',
    'comparator': 'AT_MOST',
    'target': 55,
    'unit': 'bpm',
    'cadence': 'ONGOING',
    'showOnToday': true,
    'value': 52,
    'status': 'ON_TRACK',
    'severity': 0.0,
    'progress': 1.0,
    'streak': 0,
    'history': ['DONE'],
    'summary': 'Calmer heart: resting heart rate at most 55 bpm',
  };

  Map<String, Object?> normal(String metric, num low, num high) => {
    'metric': metric,
    'label': metric,
    'unit': 'bpm',
    'low': low,
    'high': high,
    'median': (low + high) / 2,
    'days': 40,
    'value': 52,
    'lowest': 46,
    'highest': 64,
  };

  testWidgets('Today\'s tiles show your normal in the Goals layout', (
    tester,
  ) async {
    final backend = FakeBackend(settings: {'ui.goalsLayout': true})
      ..goals.add(heart);
    backend.handlers['GET /api/v1/stats/normal'] = (request) =>
        FakeBackend.json(200, {
          'date': request.options.queryParameters['date'],
          'normals': [normal('heart.resting', 50, 56)],
        });
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('tile-heart.resting')),
      200,
    );

    expect(find.byKey(const ValueKey('normal-heart.resting')), findsOneWidget);
    expect(
      find.bySemanticsLabel(RegExp('inside your normal of 50 to 56')),
      findsOneWidget,
    );
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets('the Goals tab opens with a ring for each of the last 7 days', (
    tester,
  ) async {
    final backend = FakeBackend(settings: {'ui.goalsLayout': true})
      ..goals.add(heart);
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Goals, tab 2 of 5'));
    await tester.settle();

    expect(find.byKey(const ValueKey('goalWeekStrip')), findsOneWidget);
    expect(
      find.bySemanticsLabel(RegExp('1 of 1 goals on track')),
      findsWidgets,
    );
    await tester.pump(const Duration(seconds: 2));
  });

  group('a day on the strip', () {
    GoalProgress goal(String status) => GoalProgress.fromJson(
      apiJson('GoalProgress', {...heart, 'status': status}),
    );

    test('counts goals on track or done, of those being judged', () {
      final day = goalDay([
        goal('ON_TRACK'),
        goal('DONE'),
        goal('BEHIND'),
        goal('PAUSED'),
        goal('NO_DATA'),
        goal('TOO_EARLY'),
      ]);

      expect(day.good, 2);
      expect(day.judged, 3);
    });
  });

  group('your normal', () {
    final band = yourNormal(
      MetricNormal.fromJson(
        apiJson('MetricNormal', normal('heart.resting', 50, 56)),
      ),
    )!;

    test('is on a goal\'s wrong side only past the band on that side', () {
      final atMost = [GoalProgress.fromJson(apiJson('GoalProgress', heart))];
      final atLeast = [
        GoalProgress.fromJson(
          apiJson('GoalProgress', {...heart, 'comparator': 'AT_LEAST'}),
        ),
      ];

      expect(normalWrongSide(band, 58, atMost), isTrue);
      expect(normalWrongSide(band, 48, atMost), isFalse);
      expect(normalWrongSide(band, 48, atLeast), isTrue);
      expect(normalWrongSide(band, 53, atLeast), isFalse);
      expect(normalWrongSide(band, 58, const []), isFalse);
    });

    test('is left out when the server leaves the metric out', () {
      expect(
        yourNormal(MetricNormal.fromJson(apiJson('MetricNormal', {}))),
        isNull,
      );
    });
  });
}
