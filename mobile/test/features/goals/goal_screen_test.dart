import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show Scrollable, ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/goals/goal_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// A goal's page in the Goals layout (FR-GOAL-16, FR-GOAL-17), with a
/// made-up goal and figures.
void main() {
  final weight = <String, Object?>{
    'id': 'goal-weight',
    'sectionId': 'sec-goals',
    'name': 'Lighter by spring',
    'kind': 'MEASURED',
    'metric': 'weight.trend',
    'comparator': 'AT_MOST',
    'target': 80,
    'unit': 'kg',
    'cadence': 'BY_DATE',
    'showOnToday': true,
    'value': 84.2,
    'status': 'ON_TRACK',
    'severity': 0.0,
    'progress': 0.4,
    'periodFrom': '2026-01-01',
    'periodTo': '2026-06-15',
    'expected': 84.5,
    'start': 87,
    'startedOn': '2026-01-01',
    'due': '2026-09-30',
    'neededPerWeek': -0.27,
    'streak': 0,
    'history': ['DONE', 'OFF_TRACK', 'DONE'],
    'summary': 'Lighter by spring: weight at most 80 kg',
  };

  Map<String, Object?> moving(
    String metric,
    String label,
    String verdict,
    num recent,
    num usual,
    num size,
  ) => {
    'metric': metric,
    'label': label,
    'unit': '',
    'helpsUp': true,
    'recent': recent,
    'usual': usual,
    'verdict': verdict,
    'size': size,
    'ownGoal': false,
  };

  Future<FakeBackend> openPage(
    WidgetTester tester, {
    List<Map<String, Object?>> figures = const [],
  }) async {
    final backend = FakeBackend(settings: {'ui.goalsLayout': true})
      ..goals.add(weight);
    backend.handlers['GET /api/v1/goals/goal-weight/page'] = (request) =>
        FakeBackend.json(200, {
          'date': request.options.queryParameters['date'],
          'goal': weight,
          'moving': figures,
        });
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Goals, tab 2 of 5'));
    await tester.settle();
    await tester.tap(find.byKey(const ValueKey('trendsGoal-goal-weight')));
    await tester.settle();
    return backend;
  }

  testWidgets('tapping a goal on the Goals tab opens its page, headline '
      'first', (tester) async {
    await openPage(tester);

    expect(find.byType(GoalScreen), findsOneWidget);
    expect(find.text('Lighter by spring'), findsWidgets);
    expect(find.byKey(const ValueKey('goalPageFigure')), findsOneWidget);
    expect(find.text('84.2'), findsOneWidget);
    expect(find.text('Target 80.0 kg'), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets("what's moving with it lists each figure with its verdict", (
    tester,
  ) async {
    await openPage(
      tester,
      figures: [
        moving('activity.steps', 'Steps', 'HELPING', 9100, 7400, 0.6),
        moving('sleep.duration', 'Sleep', 'WATCH', 6.1, 7.2, -0.5),
        moving('heart.resting', 'Resting heart rate', 'USUAL', 58, 58, 0),
      ],
    );
    await tester.scrollUntilVisible(
      find.text('Resting heart rate'),
      200,
      scrollable: find.byType(Scrollable).first,
    );

    expect(find.text("WHAT'S MOVING WITH IT"), findsOneWidget);
    expect(find.text('Steps'), findsOneWidget);
    expect(find.text('9,100 lately, usually 7,400'), findsOneWidget);
    expect(find.text('Helping'), findsOneWidget);
    expect(find.text('Watch'), findsOneWidget);
    expect(find.text('Usual'), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets('with nothing to compare yet, it says what it needs', (
    tester,
  ) async {
    await openPage(tester);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('goalMovingWith')),
      200,
      scrollable: find.byType(Scrollable).first,
    );

    expect(find.textContaining('Nothing to compare yet'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('goalAsk')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Ask about this goal'), findsOneWidget);
    expect(find.byKey(const ValueKey('goalPageEdit')), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  group('the pace corridor', () {
    test('runs from where the goal is today to its target on its date', () {
      final corridor = goalCorridor(GoalProgress.fromJson(weight));

      expect(corridor, hasLength(2));
      expect(corridor.first.date, DateTime(2026, 6, 15));
      expect(corridor.first.low, 84.2);
      expect(corridor.first.high, 84.5);
      expect(corridor.last.date, DateTime(2026, 9, 30));
      expect(corridor.last.low, 80);
      expect(corridor.last.high, 80);
    });

    test('is empty for a goal without a date', () {
      final ongoing = GoalProgress.fromJson({
        ...weight,
        'cadence': 'ONGOING',
        'due': null,
      });

      expect(goalCorridor(ongoing), isEmpty);
    });
  });
}
