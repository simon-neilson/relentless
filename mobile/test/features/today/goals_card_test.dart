import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show Scrollable, Switch, ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/today/edit_today_screen.dart';
import 'package:relentless/features/today/goals_card.dart';
import 'package:relentless/features/today/goals_data.dart';
import 'package:relentless/features/today/metric_tiles.dart';
import 'package:relentless/features/trends/goals_section.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Your goals on Today and Edit Today (FR-GOAL-05, FR-GOAL-06), with
/// made-up goals and figures.
void main() {
  final monday = DateTime(2026, 6, 15, 10);
  const date = '2026-06-15';

  Map<String, Object?> goal(
    String id,
    String name, {
    String kind = 'MEASURED',
    String? metric = 'workouts.count',
    String cadence = 'WEEKLY',
    String status = 'ON_TRACK',
    num target = 4,
    String unit = 'sessions',
    num? value = 2,
    double progress = 0.5,
    bool showOnToday = true,
    String? coveredBy,
    bool? ticked,
    Map<String, Object?> more = const {},
  }) => {
    'id': id,
    'sectionId': 'sec-goals',
    'name': name,
    'kind': kind,
    'metric': metric,
    'comparator': 'AT_LEAST',
    'target': target,
    'unit': unit,
    'cadence': cadence,
    'showOnToday': showOnToday,
    'coveredBy': coveredBy,
    'value': value,
    'status': status,
    'severity': 0.0,
    'progress': progress,
    'periodFrom': '2026-06-15',
    'periodTo': '2026-06-21',
    'ticked': ticked,
    'streak': ticked == true ? 3 : 0,
    'history': ['DONE', 'OFF_TRACK', 'DONE'],
    'summary': name,
    ...more,
  };

  final goals = [
    goal(
      'g1',
      'Stretch',
      kind: 'HABIT',
      metric: null,
      cadence: 'DAILY',
      status: 'TO_GO',
      target: 1,
      unit: 'days',
      value: null,
      progress: 0,
      ticked: false,
    ),
    goal('g2', 'Train 4 times a week'),
    goal(
      'g3',
      'Waist to 90 cm',
      metric: 'body.waist',
      cadence: 'BY_DATE',
      status: 'BEHIND',
      target: 90,
      unit: 'cm',
      value: 97,
      progress: 0.3,
      more: {
        'start': 100,
        'expected': 96,
        'startedOn': '2026-05-01',
        'due': '2026-09-01',
        'neededPerWeek': -0.6,
      },
    ),
    goal(
      'g4',
      'Protein',
      metric: 'intake.protein',
      cadence: 'DAILY',
      status: 'TO_GO',
      target: 150,
      unit: 'g',
      coveredBy: 'macros',
    ),
    goal('g5', 'Hidden goal', showOnToday: false),
  ];

  Future<FakeBackend> pumpToday(
    WidgetTester tester, {
    List<Map<String, Object?>>? cards,
    List<String>? metrics,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals'] = (_) =>
        FakeBackend.json(200, {'date': date, 'goals': goals});
    backend.handlers['GET /api/v1/today/layout'] = (_) =>
        FakeBackend.json(200, {
          'cards': cards ?? <Object?>[],
          'metrics': metrics ?? defaultTodayMetrics,
        });
    backend.handlers['PUT /api/v1/today/layout'] = (request) =>
        FakeBackend.json(200, request.body!);
    backend.handlers['PUT /api/v1/goals/order'] = (_) =>
        FakeBackend.json(204, '');
    backend.prefixHandlers['PUT /api/v1/goals/g1/ticks/'] = (_) =>
        FakeBackend.json(204, '');
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    return backend;
  }

  testWidgets('shows your goals first, in order, without hidden or covered '
      'ones', (tester) async {
    await pumpToday(tester);

    expect(find.byKey(const ValueKey('goalsCard')), findsOneWidget);
    expect(find.text('YOUR GOALS'), findsOneWidget);
    expect(find.text('Stretch'), findsOneWidget);
    expect(find.text('Train 4 times a week'), findsOneWidget);
    expect(find.text('Waist to 90 cm'), findsOneWidget);
    // Protein shows in the Macros card, and the hidden goal not at all.
    expect(find.byKey(const ValueKey('goal-g4')), findsNothing);
    expect(find.text('Hidden goal'), findsNothing);
    // 1 of the 3 shown is on track.
    expect(find.text('1 of 3 on track'), findsOneWidget);
    expect(find.byKey(const ValueKey('editGoals')), findsOneWidget);
    expect(find.text('2 of 4 sessions this week'), findsOneWidget);
    expect(find.text('97.0 cm now · 30% of the way'), findsOneWidget);
    expect(find.byKey(const ValueKey('goalPaceTick')), findsOneWidget);
    expect(find.text('Behind'), findsOneWidget);
    expect(find.text('Not ticked yet'), findsOneWidget);
  });

  testWidgets('a habit ticks off for the day', (tester) async {
    final backend = await pumpToday(tester);

    await tester.tap(find.byKey(const ValueKey('goalTick')));
    await tester.settle();

    expect(backend.sentTo('PUT /api/v1/goals/g1/ticks/$date'), hasLength(1));
  });

  testWidgets('a tap opens how a goal is going', (tester) async {
    await pumpToday(tester);

    await tester.tap(find.text('Waist to 90 cm'));
    await tester.settle();

    expect(find.text('Started'), findsOneWidget);
    expect(find.text('1 May · 100.0 cm'), findsOneWidget);
    expect(find.text('96.0 cm · 1.0 cm behind'), findsOneWidget);
    expect(find.text('−0.6 cm a week'), findsOneWidget);
    expect(find.text('Last 3'), findsOneWidget);
    expect(find.text('See in Trends'), findsOneWidget);
    expect(find.text('Edit goal'), findsOneWidget);
  });

  testWidgets('standard cards follow the saved layout', (tester) async {
    await pumpToday(
      tester,
      cards: [
        {'key': 'macros', 'shown': false},
        {'key': 'metrics', 'shown': false},
      ],
    );

    expect(find.text('Steps'), findsNothing);
    // With Macros hidden, the protein goal shows in Your goals instead.
    expect(find.byKey(const ValueKey('goal-g4')), findsOneWidget);
  });

  testWidgets('Edit Today saves a card hidden', (tester) async {
    final backend = await pumpToday(tester);

    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('editToday')),
      300,
      scrollable: find.byType(Scrollable).first,
    );
    await tester.tap(find.byKey(const ValueKey('editToday')));
    await tester.settle();
    expect(find.byType(EditTodayScreen), findsOneWidget);
    expect(find.text('Shows your goal: Protein'), findsOneWidget);

    final timeline = find.byKey(const ValueKey('editCard-timeline'));
    await tester.scrollUntilVisible(
      timeline,
      200,
      scrollable: find.byType(Scrollable).last,
    );
    await Scrollable.ensureVisible(tester.element(timeline), alignment: 0.5);
    await tester.pump();
    await tester.tap(
      find.descendant(of: timeline, matching: find.byType(Switch)),
    );
    await tester.settle();

    final saved = backend.sentTo('PUT /api/v1/today/layout').last.body!;
    expect(
      (saved as Map)['cards'],
      contains(equals({'key': 'timeline', 'shown': false})),
    );
    expect(backend.sentTo('PUT /api/v1/goals/order'), hasLength(1));
  });

  testWidgets('Trends opens with the goals, their periods and hit rate', (
    tester,
  ) async {
    await pumpToday(tester);

    await tester.tap(find.text('Trends'));
    await tester.settle();

    expect(find.byKey(const ValueKey('trendsGoals')), findsOneWidget);
    // Stretch: the 3 periods before (2 done, 1 off), and today still to go.
    expect(find.byKey(const ValueKey('trendsGoal-g1')), findsOneWidget);
    expect(find.text('2 of 3 days on track'), findsWidgets);
    expect(find.text('3 of 4 weeks on track'), findsWidgets);
  });

  group('shownTodayCards', () {
    test('keeps the saved order and adds new cards at the end', () {
      expect(
        shownTodayCards(
          const TodayLayout(
            cards: [
              TodayCard(key: 'timeline', shown: true),
              TodayCard(key: 'energy', shown: false),
              TodayCard(key: 'unknown', shown: true),
            ],
          ),
        ),
        ['timeline', 'budget', 'coach', 'macros', 'metrics', 'session'],
      );
      expect(shownTodayCards(null), defaultTodayCards);
    });
  });

  test('a hit rate counts judged periods only', () {
    final habit = GoalProgress.fromJson({
      'status': 'TO_GO',
      'history': ['DONE', 'OFF_TRACK', 'NO_DATA', 'ON_TRACK'],
    });
    expect(goalHits(habit), (hits: 2, total: 3));
  });

  test('the pace tick sits where the line is today', () {
    final waist = GoalProgress.fromJson({
      'cadence': 'BY_DATE',
      'start': 100,
      'target': 90,
      'expected': 96,
    });
    expect(paceShare(waist), closeTo(0.4, 1e-9));
    expect(
      paceShare(GoalProgress.fromJson({'cadence': 'DAILY', 'target': 1})),
      isNull,
    );
  });
}
