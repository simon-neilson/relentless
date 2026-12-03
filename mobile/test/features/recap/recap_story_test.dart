import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart' show MediaQuery;
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/recap/recap_story_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Your week (FR-COACH-11): Today's card and the story, with a made-up week.
void main() {
  // A Monday: the first day of the week after the story's.
  final monday = DateTime(2026, 6, 15, 10);

  List<Map<String, Object?>> days(List<num?> values, List<bool?> met) => [
    for (var i = 0; i < 7; i++)
      {
        'date': '2026-06-${(8 + i).toString().padLeft(2, '0')}',
        'value': values[i],
        'met': met[i],
      },
  ];

  Map<String, Object?> goal(
    String id,
    String name, {
    required String figure,
    required String status,
    String cadence = 'DAILY',
    String kind = 'MEASURED',
    String unit = 'steps',
    num target = 8000,
    int? daysMet,
    int daysJudged = 0,
    num? value,
    num? change,
    num? aheadOfLine,
    int streak = 0,
    List<Map<String, Object?>>? week,
  }) => {
    'id': id,
    'name': name,
    'kind': kind,
    'metric': null,
    'comparator': 'AT_LEAST',
    'target': target,
    'targetHigh': null,
    'unit': unit,
    'cadence': cadence,
    'figure': figure,
    'status': status,
    'daysMet': daysMet,
    'daysJudged': daysJudged,
    'value': value,
    'change': change,
    'aheadOfLine': aheadOfLine,
    'due': cadence == 'BY_DATE' ? '2027-03-01' : null,
    'streak': streak,
    'days': week ?? days(List.filled(7, null), List.filled(7, null)),
  };

  final recap = {
    'weekStart': '2026-06-08',
    'weekEnd': '2026-06-14',
    'ended': true,
    'hasStory': true,
    'onToday': true,
    'goalsTotal': 2,
    'goalsOnTrack': 1,
    'goals': [
      goal(
        'g1',
        'Walk more',
        figure: 'DAYS_MET',
        status: 'ON_TRACK',
        daysMet: 6,
        daysJudged: 7,
        value: 9100,
        streak: 4,
        week: days(
          [9400, 8600, 7100, 10200, 8300, 12400, 8900],
          [true, true, false, true, true, true, true],
        ),
      ),
      goal(
        'g2',
        'Workouts',
        figure: 'WEEK_TOTAL',
        status: 'BEHIND',
        cadence: 'WEEKLY',
        unit: 'sessions',
        target: 3,
        value: 2,
      ),
    ],
    'moreGoals': 0,
    'daysWithData': 7,
    'moments': [
      {
        'kind': 'STREAK',
        'goalId': 'g1',
        'name': 'Walk more',
        'value': null,
        'unit': 'steps',
        'count': 3,
        'cadence': 'DAILY',
      },
    ],
    'sessions': null,
    'figures': [],
    'food': null,
    'next': {
      'kind': 'WEEK_TARGET',
      'goalId': 'g2',
      'name': 'Workouts',
      'amount': 3,
      'unit': 'sessions',
      'comparator': 'AT_LEAST',
      'due': null,
    },
    'previousStart': null,
    'nextStart': null,
    'cardSeconds': 7,
  };

  Future<FakeBackend> pumpToday(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/recap/week'] = (_) =>
        FakeBackend.json(200, recap);
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(() => monday)],
    );
    await tester.skipSplash();
    return backend;
  }

  testWidgets('Today offers last week, and the story taps through it', (
    tester,
  ) async {
    await pumpToday(tester);

    expect(find.text('1 of 2 goals on track'), findsOneWidget);
    expect(find.text('Walk more: 3 days in a row'), findsOneWidget);

    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    expect(find.byType(RecapStoryScreen), findsOneWidget);
    expect(find.text('1 of 2'), findsOneWidget);

    // The right side moves on: the first goal's days met.
    await tester.tapAt(const Offset(350, 400));
    await tester.settle();
    expect(find.text('6 of 7'), findsOneWidget);
    expect(find.text('days at 8,000 steps or more'), findsOneWidget);
    expect(find.text('4 days in a row'), findsOneWidget);

    // The left side goes back.
    await tester.tapAt(const Offset(30, 400));
    await tester.settle();
    expect(find.text('1 of 2'), findsOneWidget);
  });

  testWidgets('a goal that slipped is said softly, and the last card says '
      'what next week needs', (tester) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    for (var i = 0; i < 2; i++) {
      await tester.tapAt(const Offset(350, 400));
      await tester.settle();
    }
    expect(find.text('Behind'), findsOneWidget);
    expect(
      find.textContaining(RegExp('missed|failed', caseSensitive: false)),
      findsNothing,
    );

    for (var i = 0; i < 2; i++) {
      await tester.tapAt(const Offset(350, 400));
      await tester.settle();
    }
    expect(find.text('3 sessions keeps Workouts on pace'), findsOneWidget);
    expect(find.text("Read your coach's review"), findsOneWidget);
    expect(find.text('Earlier weeks'), findsOneWidget);
  });

  testWidgets('each card moves on by itself, unless motion is reduced', (
    tester,
  ) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    await tester.pump(const Duration(seconds: 8));
    await tester.settle();
    expect(find.text('6 of 7'), findsOneWidget);
  });

  testWidgets('with reduced motion, cards wait for a tap', (tester) async {
    await pumpToday(tester);
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    final context = tester.element(find.byType(RecapStoryScreen));
    expect(MediaQuery.of(context).disableAnimations, isFalse);
    tester.platformDispatcher.accessibilityFeaturesTestValue =
        const FakeAccessibilityFeatures(disableAnimations: true);
    addTearDown(tester.platformDispatcher.clearAccessibilityFeaturesTestValue);
    // Opened again with reduced motion on.
    await tester.tapAt(const Offset(370, 40));
    await tester.settle();
    await tester.tap(find.text('1 of 2 goals on track'));
    await tester.settle();
    await tester.pump(const Duration(seconds: 10));
    await tester.settle();
    expect(find.text('1 of 2'), findsOneWidget);
  });
}
