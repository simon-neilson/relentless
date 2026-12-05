import '../../api/generated/relentless_api.dart';
import '../../ui/goal_chart.dart';
import 'goal_page_data.dart';

/// A goal by a date at the rate the chart shows (Simon, 5 Dec 2026;
/// FR-GOAL-16): a straight line fitted through the days on the chart.
///
/// When the goal's date is no further ahead than the range looks back (All
/// always reaches it), the chart runs on to the date and the line carries
/// the latest figure on at that rate, to where it would land. Otherwise the
/// line is drawn through just the days shown. Nothing here judges the goal:
/// its status still comes from the pace line.
class GoalProjection {
  const GoalProjection({
    required this.perWeek,
    required this.from,
    required this.fromValue,
    required this.to,
    required this.toValue,
    required this.reachesDate,
  });

  /// The fitted rate, a week.
  final double perWeek;
  final DateTime from;
  final double fromValue;
  final DateTime to;
  final double toValue;

  /// The line runs on to the goal's date, and [toValue] is where it lands.
  final bool reachesDate;

  /// Fewest days with a figure, and fewest days between the first and last,
  /// for a fitted rate to mean anything.
  static const minDays = 3;
  static const minSpanDays = 7;

  /// The projection for [goal] over [points] (the days on the chart, ending
  /// today), or null for a goal without a date or too few figures.
  static GoalProjection? of(
    GoalProgress goal,
    List<ChartPoint> points,
    GoalRange range,
  ) {
    final due = DateTime.tryParse(goal.due ?? '');
    if (goal.cadence != GoalProgressCadence.byDate || due == null) return null;
    final shown = [
      for (final p in points)
        if (p.shown case final v?) (date: p.date, value: v),
    ];
    if (shown.length < minDays) return null;
    final first = shown.first.date;
    final last = shown.last;
    if (last.date.difference(first).inDays < minSpanDays) return null;
    final fit = _fit([
      for (final s in shown)
        (x: s.date.difference(first).inDays.toDouble(), y: s.value),
    ]);
    final ahead = due.difference(last.date).inDays;
    final reaches = ahead > 0 && (range.days == null || ahead <= range.days!);
    if (reaches) {
      return GoalProjection(
        perWeek: fit.slope * 7,
        from: last.date,
        fromValue: last.value,
        to: due,
        toValue: last.value + fit.slope * ahead,
        reachesDate: true,
      );
    }
    final span = last.date.difference(first).inDays.toDouble();
    return GoalProjection(
      perWeek: fit.slope * 7,
      from: first,
      fromValue: fit.intercept,
      to: last.date,
      toValue: fit.intercept + fit.slope * span,
      reachesDate: false,
    );
  }

  /// The chart's line, with [label] by its end when it reaches the date.
  ChartProjection line(String? label) => (
    from: from,
    fromValue: fromValue,
    to: to,
    toValue: toValue,
    label: reachesDate ? label : null,
  );

  /// [points] with an empty day for each day up to the goal's date, so the
  /// chart runs on to it; [points] as they are when it doesn't.
  List<ChartPoint> extend(List<ChartPoint> points) {
    if (!reachesDate || points.isEmpty) return points;
    final last = points.last.date;
    final days = to.difference(last).inDays;
    return [
      ...points,
      for (var d = 1; d <= days; d++)
        ChartPoint(date: DateTime(last.year, last.month, last.day + d)),
    ];
  }

  /// Whether the line lands on the goal's side of [target], for a goal that
  /// started at [start].
  bool lands(double target, double start) =>
      target < start ? toValue <= target : toValue >= target;

  /// Least squares through [xy].
  static ({double slope, double intercept}) _fit(
    List<({double x, double y})> xy,
  ) {
    final n = xy.length;
    final mx = xy.fold(0.0, (s, p) => s + p.x) / n;
    final my = xy.fold(0.0, (s, p) => s + p.y) / n;
    var sxy = 0.0;
    var sxx = 0.0;
    for (final p in xy) {
      sxy += (p.x - mx) * (p.y - my);
      sxx += (p.x - mx) * (p.x - mx);
    }
    final slope = sxx == 0 ? 0.0 : sxy / sxx;
    return (slope: slope, intercept: my - slope * mx);
  }
}
