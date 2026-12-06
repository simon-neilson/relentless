import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart' show Scrollable, Text, ValueKey;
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
    // As the server works it out: (84.5 - 87) / (80 - 87).
    'paceShare': 2.5 / 7,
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
    Map<String, Object?> more = const {},
    FakeBackend? backend,
  }) async {
    final goal = {...weight, ...more};
    backend = (backend ?? FakeBackend())..goals.add(goal);
    backend.handlers['GET /api/v1/goals/goal-weight/page'] = (request) =>
        FakeBackend.json(200, {
          'date': request.options.queryParameters['date'],
          'goal': goal,
          'moving': figures,
        });
    backend.handlers['POST /api/v1/goals/goal-weight/lifecycle'] = (request) =>
        FakeBackend.json(200, {
          'date': '2026-06-15',
          'goals': [goal],
        });
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Goals, tab 2 of 5'));
    await tester.settle();
    // A paused goal is folded under the others (FR-GOAL-15).
    if (find.byKey(const ValueKey('goalCard-goal-weight')).evaluate().isEmpty) {
      await tester.tap(find.byKey(const ValueKey('goalCardsFolded')));
      await tester.settle();
    }
    await tester.tap(find.byKey(const ValueKey('goalCard-goal-weight')));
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

  testWidgets('the chart draws the rate shown as a straight line, and says '
      'it', (tester) async {
    await openPage(tester);
    final words = find.byKey(const ValueKey('goalAtThisRate'));
    await tester.scrollUntilVisible(
      words,
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(words, findsOneWidget);
    expect(
      (tester.widget(words) as Text).data,
      startsWith('At your rate over the days shown'),
    );
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets('a weekly goal charts a bar for each week, as the server '
      'counts it', (tester) async {
    final asked = <String>[];
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals/goal-weight/weeks'] = (request) {
      asked.add(request.options.queryParameters['window'] as String);
      return FakeBackend.json(200, {
        'weeks': [
          {'start': '2026-05-25', 'value': 4, 'underWay': false},
          {'start': '2026-06-01', 'value': 3, 'underWay': false},
          {'start': '2026-06-08', 'value': 1, 'underWay': true},
        ],
      });
    };
    await openPage(
      tester,
      more: {
        'metric': 'workouts.count',
        'comparator': 'AT_LEAST',
        'target': 4,
        'unit': 'sessions',
        'cadence': 'WEEKLY',
        'due': null,
      },
      backend: backend,
    );

    expect(find.text('Each week'), findsOneWidget);
    // The range's weeks, and the same weeks a year earlier.
    expect(asked, containsAll(['last:91', 'range:2025-05-25..2025-06-08']));
    expect(
      find.bySemanticsLabel(RegExp('a bar for each week. This week so far 1')),
      findsOneWidget,
    );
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

  testWidgets('a goal with milestones lists them, with Change milestones', (
    tester,
  ) async {
    await openPage(
      tester,
      more: {
        'milestones': {
          'count': 3,
          'reached': 1,
          'next': 2,
          'nextProgress': 0.3,
          'plannedFrom': 87,
          'plannedOn': '2026-01-01',
          'items': [
            {
              'number': 1,
              'value': 85,
              'due': '2026-04-01',
              'state': 'REACHED',
              'reachedOn': '2026-03-28',
              'daysEarly': 4,
              'last': false,
            },
            {
              'number': 2,
              'value': 82.5,
              'due': '2026-07-01',
              'state': 'NEXT',
              'last': false,
            },
            {
              'number': 3,
              'value': 80,
              'due': '2026-09-30',
              'state': 'AHEAD',
              'last': true,
            },
          ],
        },
      },
    );
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('goalPageMilestones')),
      200,
      scrollable: find.byType(Scrollable).first,
    );

    expect(find.byKey(const ValueKey('milestoneLine1')), findsOneWidget);
    expect(find.byKey(const ValueKey('milestoneLine3')), findsOneWidget);
    expect(find.text('Change milestones'), findsOneWidget);
    await tester.pump(const Duration(seconds: 2));
  });

  testWidgets('Pause pauses the goal', (tester) async {
    final backend = await openPage(tester);
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('goalPause')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.byKey(const ValueKey('goalPause')));
    await tester.settle();

    final sent = backend.requests.lastWhere(
      (r) => r.key == 'POST /api/v1/goals/goal-weight/lifecycle',
    );
    expect((sent.body! as Map)['action'], 'PAUSE');
    expect(find.text('Goal paused'), findsOneWidget);
    await tester.pump(const Duration(seconds: 5));
  });

  testWidgets('a paused goal says since when, and Resume can move its dates '
      'back', (tester) async {
    final backend = await openPage(
      tester,
      more: {'status': 'PAUSED', 'pausedOn': '2026-01-05'},
    );
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('goalPausedSince')),
      200,
      scrollable: find.byType(Scrollable).first,
    );
    expect(find.text('Paused since 5 Jan'), findsOneWidget);

    await tester.tap(find.byKey(const ValueKey('goalResume')));
    await tester.settle();
    expect(find.text('Move the dates back?'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('goalResumeShift')));
    await tester.settle();

    final sent = backend.requests.lastWhere(
      (r) => r.key == 'POST /api/v1/goals/goal-weight/lifecycle',
    );
    expect(sent.body, containsPair('action', 'RESUME'));
    expect(sent.body, containsPair('shift', true));
    await tester.pump(const Duration(seconds: 5));
  });

  testWidgets('Past goals ends the Goals tab, and a past goal can be made '
      'active again', (tester) async {
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals/past'] = (_) => FakeBackend.json(200, {
      'goals': [
        {
          'goal': {
            ...weight,
            'id': 'goal-old',
            'name': 'Old aim',
            'status': 'DONE',
          },
          'retiredOn': '2026-05-20',
          'reachedOn': '2026-05-12',
        },
      ],
    });
    backend.handlers['POST /api/v1/goals/goal-old/lifecycle'] = (_) =>
        FakeBackend.json(200, {'date': '2026-06-15', 'goals': []});
    tester.usePhoneScreen();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Goals, tab 2 of 5'));
    await tester.settle();
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('reactivate-goal-old')),
      300,
      scrollable: find.byType(Scrollable).first,
    );

    expect(find.text('PAST GOALS'), findsOneWidget);
    expect(find.text('Old aim'), findsOneWidget);
    expect(find.text('Reached 12 May 2026'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('reactivate-goal-old')));
    await tester.settle();
    final sent = backend.requests.lastWhere(
      (r) => r.key == 'POST /api/v1/goals/goal-old/lifecycle',
    );
    expect(sent.body, containsPair('action', 'REACTIVATE'));
    await tester.pump(const Duration(seconds: 2));
  });

  group('the pace corridor', () {
    test('runs from where the goal is today to its target on its date', () {
      final corridor = goalCorridor(
        GoalProgress.fromJson(apiJson('GoalProgress', weight)),
      );

      expect(corridor, hasLength(2));
      expect(corridor.first.date, DateTime(2026, 6, 15));
      expect(corridor.first.low, 84.2);
      expect(corridor.first.high, 84.5);
      expect(corridor.last.date, DateTime(2026, 9, 30));
      expect(corridor.last.low, 80);
      expect(corridor.last.high, 80);
    });

    test('is empty for a goal without a date', () {
      final ongoing = GoalProgress.fromJson(
        apiJson('GoalProgress', {...weight, 'cadence': 'ONGOING', 'due': null}),
      );

      expect(goalCorridor(ongoing), isEmpty);
    });
  });
}
