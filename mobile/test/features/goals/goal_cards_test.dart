import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart' show Scrollable, ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/goals/goal_cards.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// The Goals tab's goal cards (FR-GOAL-15), with made-up goals.
void main() {
  Map<String, Object?> goal(String id, String name, String status) => {
    'id': id,
    'sectionId': 'sec-goals',
    'name': name,
    'kind': 'MEASURED',
    'metric': 'activity.steps',
    'comparator': 'AT_LEAST',
    'target': 8000,
    'unit': 'steps',
    'cadence': 'BY_DATE',
    'showOnToday': true,
    'value': 7400,
    'status': status,
    'severity': 0.0,
    'progress': 0.9,
    'streak': 0,
    'history': ['DONE'],
    'summary': '$name: steps at least 8,000',
  };

  testWidgets('each goal has a card with a sparkline, and paused and reached '
      'goals fold under them', (tester) async {
    final backend = FakeBackend(settings: {'ui.goalsLayout': true})
      ..goals.addAll([
        goal('goal-a', 'More walking', 'ON_TRACK'),
        goal('goal-b', 'Resting for now', 'PAUSED'),
      ]);
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Goals, tab 2 of 5'));
    await tester.settle();

    expect(find.byKey(const ValueKey('goalCard-goal-a')), findsOneWidget);
    expect(find.byKey(const ValueKey('goalSparkline-goal-a')), findsOneWidget);
    expect(find.byKey(const ValueKey('goalCard-goal-b')), findsNothing);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('goalCardsFolded')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('1 paused or reached'), findsOneWidget);
    expect(find.byKey(const ValueKey('goalCardsAdd')), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  test('a sparkline has a figure per day, the trend where there is one', () {
    final values = sparklineValues(
      TrendResponse.fromJson(
        apiJson(
          'TrendResponse',
          apiJson('TrendResponse', {
            'series': [
              {'date': '2026-06-13', 'value': 84.0, 'trend': 84.4},
              {'date': '2026-06-15', 'value': 83.8},
            ],
          }),
        ),
      ),
      DateTime(2026, 6, 15),
      3,
    );

    expect(values, [84.4, null, 83.8]);
  });

  test('paused goals and reached dated goals are folded', () {
    GoalProgress of(String status, String cadence) => GoalProgress.fromJson(
      apiJson(
        'GoalProgress',
        apiJson('GoalProgress', {
          ...goal('g', 'G', status),
          'cadence': cadence,
        }),
      ),
    );

    expect(foldedGoal(of('PAUSED', 'DAILY')), isTrue);
    expect(foldedGoal(of('DONE', 'BY_DATE')), isTrue);
    expect(foldedGoal(of('DONE', 'DAILY')), isFalse);
    expect(foldedGoal(of('ON_TRACK', 'BY_DATE')), isFalse);
  });
}
