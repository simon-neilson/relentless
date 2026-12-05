import 'package:flutter_test/flutter_test.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/l10n/app_localizations.dart';
import 'package:relentless/routing/app_routes.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/today/edit_today_screen.dart';
import 'package:relentless/features/today/goals_card.dart';
import 'package:relentless/features/today/goals_data.dart';
import 'package:relentless/features/today/metric_tiles.dart';
import 'package:relentless/features/trends/goals_section.dart';

import '../../helpers/api_spec.dart';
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
    // As the server sends it: whether the row shows "3 / 5".
    'showsCount': true,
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
        // As the server works it out: (96 - 100) / (90 - 100).
        'paceShare': 0.4,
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
    List<Map<String, Object?>>? shownGoals,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals'] = (_) =>
        FakeBackend.json(200, {'date': date, 'goals': shownGoals ?? goals});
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
    // 1 of the 3 shown is on track, in the hero over the rows.
    expect(find.byKey(const ValueKey('goalHero')), findsOneWidget);
    expect(find.text('1 of 3'), findsOneWidget);
    expect(find.text('1/3'), findsOneWidget);
    expect(find.byKey(const ValueKey('editGoals')), findsOneWidget);
    // A weekly count shows its figure over its target, with the target in
    // words under its name.
    expect(find.text('2'), findsOneWidget);
    expect(find.text('/ 4'), findsOneWidget);
    expect(find.text('4 sessions a week'), findsOneWidget);
    expect(find.text('97.0 cm now · 30% of the way'), findsOneWidget);
    expect(find.byKey(const ValueKey('goalPaceTick')), findsOneWidget);
    expect(find.text('Behind'), findsOneWidget);
    expect(find.text('Not ticked yet'), findsOneWidget);
  });

  testWidgets('a goal whose metric has no source waits for data, one that '
      'lost it is paused, and a late one gets the (!) (FR-MET-07)', (
    tester,
  ) async {
    Map<String, Object?> source(String hold, String state, String cause) => {
      'hold': hold,
      'metric': {
        'metric': 'sleep.duration',
        'label': 'Sleep',
        'state': state,
        'cause': cause,
        'lastOn': '2026-06-08',
        'types': [
          {'key': 'sleep', 'health': 'NO_DATA'},
        ],
        'logged': false,
      },
    };
    await pumpToday(
      tester,
      shownGoals: [
        goal(
          'w1',
          'Sleep 8 hours',
          metric: 'sleep.duration',
          cadence: 'DAILY',
          status: 'NO_DATA',
          unit: 'h',
          value: null,
          more: {'source': source('WAITING_FOR_DATA', 'NO_SOURCE', 'NEVER')},
        ),
        goal(
          'p1',
          'Resting heart rate under 60',
          metric: 'heart.resting',
          cadence: 'DAILY',
          status: 'PAUSED',
          unit: 'bpm',
          more: {
            'source': source('PAUSED', 'NO_SOURCE', 'GONE'),
            'showsCount': false,
          },
        ),
        goal(
          'l1',
          'Walk 10,000 steps',
          metric: 'activity.steps',
          cadence: 'DAILY',
          status: 'NO_DATA',
          unit: 'steps',
          value: null,
          more: {'source': source('LATE', 'LATE', 'STOPPED')},
        ),
      ],
    );

    expect(find.text('Waiting for data'), findsOneWidget);
    expect(find.text('Behind'), findsNothing);
    expect(
      find.textContaining('Paused: Sleep stopped coming in'),
      findsOneWidget,
    );
    expect(find.byKey(const ValueKey('goalLate-l1')), findsOneWidget);
  });

  testWidgets('a habit ticks off for the day', (tester) async {
    final backend = await pumpToday(tester);

    await tester.tap(find.byKey(const ValueKey('goalTick')));
    await tester.settle();

    expect(backend.sentTo('PUT /api/v1/goals/g1/ticks/$date'), hasLength(1));
  });

  testWidgets('a tap opens the goal\'s page (FR-GOAL-16)', (tester) async {
    await pumpToday(tester);

    await tester.tap(find.text('Waist to 90 cm'));
    await tester.settle();

    expect(tester.location, AppRoutes.goal('g3'));
  });

  Map<String, Object?> weightGoal({
    String status = 'ON_TRACK',
    num? value = 100.8,
    Map<String, Object?> more = const {},
  }) => goal(
    'w1',
    'Target weight 95kg',
    metric: 'weight.trend',
    cadence: 'ONGOING',
    status: status,
    target: 95,
    unit: 'kg',
    value: value,
    progress: 0.2,
    more: {
      'comparator': 'EQUAL',
      'summary': 'Target weight 95kg: 95 kg',
      'history': ['NO_DATA', 'TOO_EARLY', 'ON_TRACK'],
      ...more,
    },
  );

  testWidgets('an ongoing weight goal shows which way it is heading, and '
      'its target once', (tester) async {
    await pumpToday(
      tester,
      shownGoals: [
        weightGoal(
          more: {'start': 102, 'startedOn': '2026-05-15', 'recentChange': -0.9},
        ),
      ],
    );
    expect(find.text('100.8 kg, last 7 days'), findsOneWidget);

    // How it's going, as its page and an id-less row show it.
    await tester.pumpWidget(
      ProviderScope(
        child: MaterialApp(
          localizationsDelegates: AppLocalizations.localizationsDelegates,
          supportedLocales: AppLocalizations.supportedLocales,
          home: Scaffold(
            body: SingleChildScrollView(
              child: GoalDetail(
                goal: GoalProgress.fromJson(
                  apiJson(
                    'GoalProgress',
                    weightGoal(
                      more: {
                        'start': 102,
                        'startedOn': '2026-05-15',
                        'recentChange': -0.9,
                      },
                    ),
                  ),
                ),
              ),
            ),
          ),
        ),
      ),
    );

    expect(find.text('Target weight 95kg: 95 kg'), findsNothing);
    expect(find.text('Target'), findsOneWidget);
    expect(find.text('95 kg'), findsOneWidget);
    expect(find.text('15 May · 102.0 kg'), findsOneWidget);
    expect(find.text('Last 2 weeks'), findsOneWidget);
    expect(find.text('−0.9 kg'), findsOneWidget);
    expect(find.text('Last 3 weeks'), findsOneWidget);
    // On track, so no hint about adding a date.
    expect(find.textContaining('No date set'), findsNothing);
  });

  testWidgets('a weight goal with few weigh-ins says so rather than behind', (
    tester,
  ) async {
    await pumpToday(
      tester,
      shownGoals: [
        weightGoal(status: 'TOO_EARLY'),
        {
          ...weightGoal(status: 'NO_DATA', value: null),
          'id': 'w2',
          'name': 'Weight',
        },
      ],
    );

    expect(
      find.text('100.8 kg · too few weigh-ins to see the trend'),
      findsOneWidget,
    );
    expect(find.text('No weigh-in in the last 7 days'), findsOneWidget);
    expect(find.text('Behind'), findsNothing);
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
      contains(equals({'key': 'timeline', 'shown': false, 'auto': false})),
    );
    expect(backend.sentTo('PUT /api/v1/goals/order'), hasLength(1));
  });

  testWidgets('Everything else opens with the goals, their periods and hit '
      'rate', (tester) async {
    await pumpToday(tester);

    await tester.goTo(AppRoutes.trends);

    expect(find.byKey(const ValueKey('trendsGoals')), findsOneWidget);
    // Stretch: the 3 periods before (2 done, 1 off), and today still to go.
    expect(find.byKey(const ValueKey('trendsGoal-g1')), findsOneWidget);
    expect(find.text('2 of 3 days on track'), findsWidgets);
    expect(find.text('3 of 4 weeks on track'), findsWidgets);
  });

  group('shownTodayCards', () {
    test('keeps the saved order and adds new cards at the end, Your week '
        'first', () {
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
        [
          'recap',
          'timeline',
          'budget',
          'coach',
          'macros',
          'metrics',
          'session',
        ],
      );
      // Until the layout loads, the food cards wait for it (FR-TRD-12).
      expect(shownTodayCards(null), [
        'recap',
        'coach',
        'metrics',
        'session',
        'timeline',
      ]);
    });

    test('a food card follows the server unless set by hand (FR-TRD-12)', () {
      expect(
        shownTodayCards(
          const TodayLayout(
            cards: [
              TodayCard(key: 'budget', shown: false, auto: true),
              TodayCard(key: 'coach', shown: true),
              TodayCard(key: 'energy', shown: false, auto: true),
              TodayCard(key: 'macros', shown: true, auto: false),
              TodayCard(key: 'metrics', shown: true),
              TodayCard(key: 'session', shown: true),
              TodayCard(key: 'timeline', shown: true),
            ],
            foodInUse: false,
          ),
        ),
        ['recap', 'coach', 'macros', 'metrics', 'session', 'timeline'],
      );
    });
  });

  test('a hit rate counts judged periods only', () {
    final habit = GoalProgress.fromJson(
      apiJson('GoalProgress', {
        'status': 'TO_GO',
        'history': ['DONE', 'OFF_TRACK', 'NO_DATA', 'ON_TRACK'],
      }),
    );
    expect(goalHits(habit), (hits: 2, total: 3));
  });
}
