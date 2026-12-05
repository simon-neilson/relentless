import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/goals/goal_page_data.dart';
import 'package:relentless/features/goals/goal_projection.dart';
import 'package:relentless/ui/goal_chart.dart';

// Made-up figures: a steady fall of 0.1 a day from 90.
List<ChartPoint> _days(int count, {DateTime? end}) {
  final last = end ?? DateTime(2026, 12, 5);
  return [
    for (var i = 0; i < count; i++)
      ChartPoint(
        date: DateTime(last.year, last.month, last.day - (count - 1 - i)),
        trend: 90 - 0.1 * i,
      ),
  ];
}

GoalProgress _goal({String? due = '2027-01-04', bool byDate = true}) =>
    GoalProgress(
      actions: const [],
      canBreakDown: false,
      comparator: GoalProgressComparator.atLeast,
      history: const [],
      id: '',
      kind: GoalProgressKind.measured,
      name: '',
      onDeficit: false,
      parts: const [],
      periodFrom: '',
      periodTo: '',
      progress: 0,
      sectionId: '',
      severity: 0,
      showOnToday: false,
      status: GoalProgressStatus.done,
      streak: 0,
      summary: '',
      unit: '',
      cadence: byDate
          ? GoalProgressCadence.byDate
          : GoalProgressCadence.ongoing,
      due: due,
      target: 84,
      start: 90,
    );

void main() {
  test('runs on to a date the range reaches, at the rate shown', () {
    final points = _days(30);
    final p = GoalProjection.of(_goal(), points, GoalRange.month)!;
    expect(p.reachesDate, isTrue);
    expect(p.perWeek, closeTo(-0.7, 1e-9));
    expect(p.from, DateTime(2026, 12, 5));
    expect(p.fromValue, closeTo(87.1, 1e-9));
    // 30 days on at 0.1 a day.
    expect(p.to, DateTime(2027, 1, 4));
    expect(p.toValue, closeTo(84.1, 1e-9));
    expect(p.lands(84, 90), isFalse);
    final extended = p.extend(points);
    expect(extended.length, 60);
    expect(extended.last.date, DateTime(2027, 1, 4));
    expect(extended.last.shown, isNull);
    expect(p.line('x').label, 'x');
  });

  test('a date beyond the range gets a line through just the days shown', () {
    final points = _days(30);
    final p = GoalProjection.of(
      _goal(due: '2027-03-01'),
      points,
      GoalRange.month,
    )!;
    expect(p.reachesDate, isFalse);
    expect(p.from, points.first.date);
    expect(p.to, points.last.date);
    expect(p.fromValue, closeTo(90, 1e-9));
    expect(p.toValue, closeTo(87.1, 1e-9));
    expect(p.extend(points), same(points));
    expect(p.line('x').label, isNull);
  });

  test('All always reaches the date', () {
    final p = GoalProjection.of(
      _goal(due: '2028-01-01'),
      _days(30),
      GoalRange.all,
    )!;
    expect(p.reachesDate, isTrue);
  });

  test('nothing for a goal without a date, or too few days', () {
    expect(
      GoalProjection.of(_goal(byDate: false), _days(30), GoalRange.month),
      isNull,
    );
    expect(
      GoalProjection.of(_goal(due: null), _days(30), GoalRange.month),
      isNull,
    );
    expect(GoalProjection.of(_goal(), _days(2), GoalRange.month), isNull);
    expect(GoalProjection.of(_goal(), _days(5), GoalRange.month), isNull);
  });

  test('a goal past its date gets the line through the days shown', () {
    final p = GoalProjection.of(
      _goal(due: '2026-11-01'),
      _days(30),
      GoalRange.month,
    )!;
    expect(p.reachesDate, isFalse);
  });
}
