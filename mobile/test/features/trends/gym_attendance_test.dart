import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:material_ui/material_ui.dart'
    show DateTimeRange, Scrollable, ValueKey;
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/trends/gym_attendance.dart';
import 'package:relentless/features/trends/metric_screen.dart';
import 'package:relentless/features/trends/trends_data.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Gym attendance on Trends (FR-TRN-29), with made-up gym days.
void main() {
  DateTime d(int month, int day) => DateTime(2026, month, day);
  // Monday 15 June 2026.
  final monday = d(6, 15);
  final wednesday = d(6, 17);

  TrendRange period(TrendPeriod p) => (period: p, from: null, to: null);

  group('the days asked for', () {
    test('7D is this week so far', () {
      final days = attendanceDays(period(TrendPeriod.days7), wednesday)!;
      expect(days.start, monday);
      expect(days.end, wednesday);
    });

    test('longer periods start at the week the period starts in', () {
      // 30 days back from Wednesday 17 June is Tuesday 19 May: its week
      // starts Monday 18 May.
      expect(
        attendanceDays(period(TrendPeriod.days30), wednesday)!.start,
        d(5, 18),
      );
      // With weeks starting on Sunday, it's Sunday 17 May.
      expect(
        attendanceDays(
          period(TrendPeriod.days30),
          wednesday,
          weekStart: DateTime.sunday,
        )!.start,
        d(5, 17),
      );
      expect(attendanceDays(period(TrendPeriod.all), wednesday), isNull);
      expect(attendanceWindow(null), 'all');
      expect(
        attendanceWindow(DateTimeRange(start: d(5, 18), end: wednesday)),
        'range:2026-05-18..2026-06-17',
      );
    });
  });

  group('weeks', () {
    test('count each gym day once, and mark the week under way', () {
      final weeks = attendanceWeeks(
        {d(6, 1), d(6, 2), d(6, 4), d(6, 8), d(6, 15), d(6, 16)},
        first: d(6, 1),
        last: wednesday,
      );
      expect(weeks.map((w) => w.start), [d(6, 1), d(6, 8), d(6, 15)]);
      expect(weeks.map((w) => w.days), [3, 1, 2]);
      expect(weeks.map((w) => w.full), [true, true, false]);
      // The average leaves out the week under way.
      expect(averagePerWeek(weeks), 2);
    });

    test('all time starts at the week of the first gym day', () {
      final weeks = attendanceWeeks(
        {d(6, 3), d(6, 16)},
        first: null,
        last: wednesday,
      );
      expect(weeks.first.start, d(6, 1));
      expect(weeks, hasLength(3));
      expect(attendanceWeeks(const {}, first: null, last: wednesday), isEmpty);
    });

    test('the gym days are those with a value', () {
      final series = [
        TrendPoint(newHigh: false, newLow: false, date: '2026-06-15', value: 1),
        TrendPoint(newHigh: false, newLow: false, date: '2026-06-16', value: 0),
        TrendPoint(newHigh: false, newLow: false, date: '2026-06-17'),
      ];
      expect(gymDaysIn(series), {monday});
    });
  });

  test('the goal is a days or workouts a week goal', () {
    GoalProgress goal(String metric, {String cadence = 'WEEKLY'}) =>
        GoalProgress.fromJson(
          apiJson(
            'GoalProgress',
            apiJson('GoalProgress', {
              'id': metric,
              'kind': 'MEASURED',
              'metric': metric,
              'comparator': 'AT_LEAST',
              'target': 5,
              'cadence': cadence,
            }),
          ),
        );
    final sessions = SessionCategoriesResponse.fromJson(
      apiJson(
        'SessionCategoriesResponse',
        apiJson(
          'SessionCategoriesResponse',
          FakeBackend.starterSessionCatalog(),
        ),
      ),
    );
    const days = 'sessions.workout.strength.days';
    num? of(List<GoalProgress>? goals) =>
        attendanceGoal(goals, days, sessions: sessions);
    expect(of([goal('intake.protein'), goal(days)]), 5);
    // The type's count, its whole category's, and older names for them.
    expect(of([goal('sessions.workout.strength.count')]), 5);
    expect(of([goal('sessions.workout.count')]), 5);
    expect(of([goal('gym.days')]), 5);
    expect(of([goal('workouts.count')]), 5);
    // Minutes aren't days, and another category's days aren't these.
    expect(of([goal('sessions.workout.strength.minutes')]), isNull);
    expect(of([goal('sessions.practice.days')]), isNull);
    expect(of([goal(days, cadence: 'DAILY')]), isNull);
    expect(of(null), isNull);
  });

  Future<FakeBackend> openTrends(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/goals'] = (_) => FakeBackend.json(200, {
      'date': '2026-06-15',
      'goals': [
        {
          'id': 'g1',
          'sectionId': 'sec-goals',
          'name': 'Train 5 days a week',
          'kind': 'MEASURED',
          'metric': 'gym.days',
          'comparator': 'AT_LEAST',
          'target': 5,
          'unit': 'days',
          'cadence': 'WEEKLY',
          'showOnToday': true,
          'value': 1,
          'status': 'ON_TRACK',
          'severity': 0.0,
          'progress': 0.2,
          'periodFrom': '2026-06-15',
          'periodTo': '2026-06-21',
          'history': ['DONE', 'BEHIND'],
          'summary': 'Train 5 days a week',
        },
      ],
    });
    await tester.pumpApp(
      backend: backend,
      overrides: [
        clockProvider.overrideWithValue(() => DateTime(2026, 6, 15, 10)),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Trends, tab 4 of 5'));
    await tester.settle();
    return backend;
  }

  final card = find.byKey(const ValueKey('trendsGymAttendance'));

  testWidgets('shows weeks against the goal, and opens the Gym days chart', (
    tester,
  ) async {
    final backend = await openTrends(tester);
    await tester.tap(find.text('90D'));
    await tester.settle();
    await tester.scrollUntilVisible(
      card,
      300,
      scrollable: find.byType(Scrollable).first,
    );

    expect(card, findsOneWidget);
    expect(
      backend
          .sentTo('GET /api/v1/trends')
          .map((r) => r.options.queryParameters['window']),
      contains('range:2026-03-16..2026-06-15'),
    );
    expect(find.text('This week so far'), findsOneWidget);
    expect(find.text('1 of 5'), findsOneWidget);
    expect(find.textContaining('goal of 5, hit'), findsOneWidget);

    await tester.drag(find.byType(Scrollable).first, const Offset(0, -200));
    await tester.settle();
    await tester.tap(find.text('This week so far'));
    await tester.settle();
    expect(find.byType(MetricScreen), findsOneWidget);
  });

  testWidgets('7D shows this week as its days', (tester) async {
    await openTrends(tester);
    await tester.tap(find.text('7D'));
    await tester.settle();
    await tester.scrollUntilVisible(
      card,
      300,
      scrollable: find.byType(Scrollable).first,
    );

    expect(card, findsOneWidget);
    expect(find.text('Average, full weeks'), findsNothing);
    expect(find.textContaining('goal of 5, hit'), findsNothing);
    await tester.settle();
  });
}
