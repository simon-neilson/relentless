import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show Scrollable, ValueKey;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/today/metric_tiles.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Milestones on Today's goal rows (FR-GOAL-18 to FR-GOAL-20), with made-up
/// figures.
void main() {
  final monday = DateTime(2026, 12, 7, 10);
  const date = '2026-12-07';

  Map<String, Object?> weight({
    Map<String, Object?>? milestones,
    bool canBreakDown = false,
    List<String> actions = const [],
    String status = 'ON_TRACK',
  }) => {
    'id': 'w1',
    'sectionId': 'sec-goals',
    'name': 'Weight',
    'kind': 'MEASURED',
    'metric': 'weight.trend',
    'comparator': 'AT_MOST',
    'target': 95,
    'unit': 'kg',
    'cadence': 'BY_DATE',
    'showOnToday': true,
    'value': 101.9,
    'status': status,
    'severity': 0.0,
    'progress': 0.3,
    'periodFrom': '2026-12-01',
    'periodTo': '2027-06-01',
    'start': 104,
    'startedOn': '2026-12-01',
    'due': '2027-06-01',
    'expected': 102.0,
    'streak': 0,
    'history': <String>[],
    'summary': 'Weight: 95 kg by 1 Jun',
    'milestones': milestones,
    'canBreakDown': canBreakDown,
    'actions': actions,
  };

  const milestones = {
    'count': 3,
    'reached': 1,
    'next': 2,
    'nextProgress': 0.4,
    'toGo': 0.4,
    'plannedFrom': 104,
    'plannedOn': '2026-12-01',
    'items': [
      {
        'number': 1,
        'value': 102.5,
        'due': '2027-01-01',
        'state': 'REACHED',
        // A week ago: its moment has had its days on Today.
        'reachedOn': '2026-11-30',
        'daysEarly': 32,
        'last': false,
      },
      {
        'number': 2,
        'value': 101.5,
        'due': '2027-03-01',
        'state': 'NEXT',
        'last': false,
      },
      {
        'number': 3,
        'value': 95,
        'due': '2027-06-01',
        'state': 'AHEAD',
        'last': true,
      },
    ],
  };

  Future<FakeBackend> pumpToday(
    WidgetTester tester,
    Map<String, Object?> goal,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals'] = (_) => FakeBackend.json(200, {
      'date': date,
      'goals': [goal],
    });
    backend.handlers['GET /api/v1/today/layout'] = (_) => FakeBackend.json(
      200,
      {'cards': <Object?>[], 'metrics': defaultTodayMetrics},
    );
    backend.handlers['POST /api/v1/goals/milestones/plan'] = (_) =>
        FakeBackend.json(200, {
          'start': 101.9,
          'startedOn': date,
          'due': '2027-06-01',
          'everyWeeks': 4,
          'unit': 'kg',
          'milestones': [
            {'value': 100.6, 'due': '2027-01-04'},
            {'value': 99.3, 'due': '2027-02-01'},
            {'value': 95, 'due': '2027-06-01'},
          ],
          'paces': <Object?>[],
          'problem': null,
        });
    // A goal's row opens its page (FR-GOAL-16), where its milestones and
    // choices are.
    backend.handlers['GET /api/v1/goals/w1/page'] = (_) => FakeBackend.json(
      200,
      {'date': date, 'goal': goal, 'moving': <Object?>[]},
    );
    backend.handlers['POST /api/v1/goals/w1/lifecycle'] = (_) =>
        FakeBackend.json(200, {'date': date, 'goals': <Object?>[]});
    backend.handlers['PUT /api/v1/goals/w1/milestones'] = (_) =>
        FakeBackend.json(200, {
          'date': date,
          'goals': [goal],
        });
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    return backend;
  }

  testWidgets('a goal with milestones leads with the next one and its track', (
    tester,
  ) async {
    await pumpToday(tester, weight(milestones: milestones));

    expect(find.text('Milestone 2 of 3'), findsOneWidget);
    expect(find.text('101.9 → 101.5 kg by 1 Mar'), findsOneWidget);
    expect(find.byKey(const ValueKey('milestoneSegment1')), findsOneWidget);
    expect(find.byKey(const ValueKey('milestoneSegment3')), findsOneWidget);
    expect(find.byKey(const ValueKey('goalPaceTick')), findsNothing);

    await tester.tap(find.text('Weight'));
    await tester.settle();
    expect(find.text('1 of 3 reached'), findsOneWidget);
    await tester.scrollUntilVisible(
      find.text('Reached 30 Nov · 32 days early'),
      200,
      scrollable: find.byType(Scrollable).last,
    );
    expect(find.text('Reached 30 Nov · 32 days early'), findsOneWidget);
    expect(find.text('Change milestones'), findsOneWidget);
  });

  testWidgets('a milestone reached plays its moment once, until closed', (
    tester,
  ) async {
    final items = [...milestones['items']! as List<Object?>];
    items[0] = {
      ...items[0]! as Map<String, Object?>,
      'reachedOn': '2026-12-06',
      'daysEarly': 26,
    };
    await pumpToday(
      tester,
      weight(milestones: {...milestones, 'items': items}),
    );

    expect(
      find.byKey(const ValueKey('milestoneMoment-w1:1:2027-01-01')),
      findsOneWidget,
    );
    expect(find.text('MILESTONE 1 OF 3'), findsOneWidget);
    expect(find.text('Weight · 26 days early'), findsOneWidget);
    expect(find.text('next, by 1 Mar'), findsOneWidget);
    // The row moves on to the next one.
    expect(find.text('Milestone 2 of 3'), findsOneWidget);

    await tester.tap(find.byKey(const ValueKey('milestoneMomentClose')));
    await tester.settle();
    expect(find.text('MILESTONE 1 OF 3'), findsNothing);
    expect(find.text('Milestone 2 of 3'), findsOneWidget);
  });

  testWidgets('a long goal breaks into milestones from the plan', (
    tester,
  ) async {
    final backend = await pumpToday(tester, weight(canBreakDown: true));

    await tester.tap(find.text('Weight'));
    await tester.settle();
    await tester.tapText('Break into milestones');
    await tester.settle();

    expect(find.text('100.6 kg by 4 Jan'), findsOneWidget);
    expect(find.text('From 101.9 kg today'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('saveMilestones')));
    await tester.settle();

    final sent = backend.sentTo('PUT /api/v1/goals/w1/milestones');
    expect(sent, hasLength(1));
    final body = sent.single.body! as Map<String, Object?>;
    // The goal itself is never sent: it's always the last.
    expect(body['milestones'], [
      {'due': '2027-01-04', 'value': 100.6},
      {'due': '2027-02-01', 'value': 99.3},
    ]);
    expect(find.text('Milestones saved'), findsOneWidget);
  });

  testWidgets('a reached goal offers Keep, Raise or Retire, and retiring '
      'can be undone', (tester) async {
    final backend = await pumpToday(
      tester,
      weight(status: 'DONE', actions: ['KEEP', 'RAISE', 'RETIRE']),
    );

    await tester.tap(find.text('Weight'));
    await tester.settle();
    expect(find.text('Reached. What\'s next?'), findsOneWidget);
    expect(find.text('Keep it'), findsOneWidget);
    expect(find.text('Raise it'), findsOneWidget);

    // The choice under the headline; the page's own Retire is further down.
    await tester.tap(find.text('Retire it').first);
    await tester.settle();
    final sent = backend.sentTo('POST /api/v1/goals/w1/lifecycle');
    expect((sent.single.body! as Map<String, Object?>)['action'], 'RETIRE');
    expect(find.text('Goal retired'), findsOneWidget);

    await tester.tap(find.text('Undo'));
    await tester.settle();
    final undone = backend.sentTo('POST /api/v1/goals/w1/lifecycle');
    expect((undone.last.body! as Map<String, Object?>)['action'], 'REACTIVATE');
  });

  testWidgets('a passed-by milestone offers a re-plan', (tester) async {
    final backend = await pumpToday(
      tester,
      weight(milestones: milestones, actions: ['REPLAN']),
    );

    await tester.tap(find.text('Weight'));
    await tester.settle();
    await tester.tapText('Re-plan from here');
    await tester.settle();

    final sent = backend.sentTo('POST /api/v1/goals/w1/lifecycle');
    expect((sent.single.body! as Map<String, Object?>)['action'], 'REPLAN');
    expect(find.text('Goal updated'), findsOneWidget);
  });
}
