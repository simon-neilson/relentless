import 'package:material_ui/material_ui.dart' show DateTimeRange, DateUtils;

/// The date ranges the Sessions screen filters by (FR-TRN-25).
enum SessionRange {
  thisWeek,
  lastWeek,
  thisMonth,
  lastMonth,
  last90Days,
  thisYear,
  all,
  custom,
}

/// A range's first and last day, both included; null for All.
///
/// [weekStart] is the first day of the week as [DateTime.weekday] counts it:
/// 1 for Monday to 7 for Sunday. [picked] is the range for [SessionRange.custom].
DateTimeRange? sessionDays(
  SessionRange range,
  DateTime today, {
  int weekStart = DateTime.monday,
  DateTimeRange? picked,
}) {
  final day = DateUtils.dateOnly(today);
  final week = weekOf(day, weekStart: weekStart);
  return switch (range) {
    SessionRange.thisWeek => DateTimeRange(start: week, end: day),
    SessionRange.lastWeek => DateTimeRange(
      start: DateTime(week.year, week.month, week.day - 7),
      end: DateTime(week.year, week.month, week.day - 1),
    ),
    SessionRange.thisMonth => DateTimeRange(
      start: DateTime(day.year, day.month),
      end: day,
    ),
    SessionRange.lastMonth => DateTimeRange(
      start: DateTime(day.year, day.month - 1),
      end: DateTime(day.year, day.month, 0),
    ),
    SessionRange.last90Days => DateTimeRange(
      start: DateTime(day.year, day.month, day.day - 89),
      end: day,
    ),
    SessionRange.thisYear => DateTimeRange(start: DateTime(day.year), end: day),
    SessionRange.all => null,
    SessionRange.custom => picked,
  };
}

/// The first day of the week [day] is in.
DateTime weekOf(DateTime day, {int weekStart = DateTime.monday}) {
  final d = DateUtils.dateOnly(day);
  return DateTime(d.year, d.month, d.day - (d.weekday - weekStart) % 7);
}
