import 'dart:math' as math;

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart' hide TextDirection;
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../profile/profile_setup.dart';
import '../stats/stats_format.dart';
import '../today/today_data.dart';
import '../train/session_kinds_providers.dart';
import '../train/session_range.dart';
import 'goals_section.dart';
import 'trends_data.dart';

/// The figures the card can show for a category or type: its days (1 on a
/// day with any of its sessions, so a session logged in Train and a
/// device's record of it count once) and its count.
const _attendanceFigures = ['days', 'count'];

/// One week of gym attendance.
///
/// [full] is false for a week the period cuts short, such as this one.
typedef AttendanceWeek = ({DateTime start, int days, bool full});

/// The days the card asks for: whole weeks over the period, ending today.
/// Null for All, which starts at the first gym day.
DateTimeRange? attendanceDays(
  TrendRange range,
  DateTime today, {
  int weekStart = DateTime.monday,
}) {
  final day = DateUtils.dateOnly(today);
  DateTimeRange back(int days) => DateTimeRange(
    start: weekOf(
      DateTime(day.year, day.month, day.day - days + 1),
      weekStart: weekStart,
    ),
    end: day,
  );
  return switch (range.period) {
    TrendPeriod.days7 => DateTimeRange(
      start: weekOf(day, weekStart: weekStart),
      end: day,
    ),
    TrendPeriod.days30 => back(30),
    TrendPeriod.days90 => back(90),
    TrendPeriod.year => back(365),
    TrendPeriod.all => null,
    TrendPeriod.custom => DateTimeRange(
      start: weekOf(range.from!, weekStart: weekStart),
      end: range.to!.isAfter(day) ? day : DateUtils.dateOnly(range.to!),
    ),
  };
}

/// The stats window for [days]: the range, or all time.
String attendanceWindow(DateTimeRange? days) => days == null
    ? 'all'
    : 'range:${ApiDate.of(days.start)}..${ApiDate.of(days.end)}';

/// The days in [series] that were gym days.
Set<DateTime> gymDaysIn(List<TrendPoint> series) => {
  for (final point in series)
    if ((point.value ?? 0) > 0 && point.date != null)
      DateUtils.dateOnly(DateTime.parse(point.date!)),
};

/// Each week from the first day to the last, oldest first, with its gym days.
/// With no first day (All), weeks start at the first gym day's.
List<AttendanceWeek> attendanceWeeks(
  Set<DateTime> gymDays, {
  required DateTime? first,
  required DateTime last,
  int weekStart = DateTime.monday,
}) {
  final start =
      first ??
      (gymDays.isEmpty
          ? null
          : gymDays.reduce((a, b) => a.isBefore(b) ? a : b));
  if (start == null) return const [];
  final end = DateUtils.dateOnly(last);
  final weeks = <AttendanceWeek>[];
  var week = weekOf(start, weekStart: weekStart);
  while (!week.isAfter(end)) {
    final next = DateTime(week.year, week.month, week.day + 7);
    var days = 0;
    for (
      var d = week;
      d.isBefore(next);
      d = DateTime(d.year, d.month, d.day + 1)
    ) {
      if (gymDays.contains(d)) days++;
    }
    final lastDay = DateTime(next.year, next.month, next.day - 1);
    weeks.add((start: week, days: days, full: !lastDay.isAfter(end)));
    week = next;
  }
  return weeks;
}

/// The average days a week over the full weeks, or null with none.
double? averagePerWeek(List<AttendanceWeek> weeks) {
  final full = [
    for (final w in weeks)
      if (w.full) w.days,
  ];
  return full.isEmpty ? null : full.reduce((a, b) => a + b) / full.length;
}

/// The days-a-week goal the chart draws for [metric]'s sessions: an active
/// weekly goal on the days or the count of the same type, or of its whole
/// category, such as "train 5 days a week". Older names count as what they
/// mean. Null with none.
num? attendanceGoal(
  List<GoalProgress>? goals,
  String metric, {
  SessionCategoriesResponse? sessions,
}) {
  final owner = _owner(sessionMetricMeaning(sessions, metric));
  final category = owner.split('.').take(2).join('.');
  bool counts(String? goalMetric) {
    if (goalMetric == null) return false;
    final meaning = sessionMetricMeaning(sessions, goalMetric);
    final of = _owner(meaning);
    return meaning == metric ||
        ((of == owner || of == category) &&
            _attendanceFigures.any((f) => meaning.endsWith('.$f')));
  }

  for (final goal in goals ?? const <GoalProgress>[]) {
    if (counts(goal.metric) &&
        goal.cadence == GoalProgressCadence.weekly &&
        (goal.comparator == null ||
            goal.comparator == GoalProgressComparator.atLeast) &&
        goal.target != null &&
        goal.target! > 0) {
      return goal.target;
    }
  }
  return null;
}

/// What the card shows, worked out from Trends' period, the gym days in it
/// and the goal.
typedef GymAttendance = ({
  String metric,
  String name,
  TrendPeriod period,
  DateTime today,
  DateTime thisWeek,
  Set<DateTime> gymDays,
  List<AttendanceWeek> weeks,
  num? goal,
});

/// `sessions.<category>[.<type>]` for a session metric's name.
String _owner(String metric) {
  final dot = metric.lastIndexOf('.');
  return dot < 0 ? metric : metric.substring(0, dot);
}

/// Attendance on Trends (FR-TRN-29, FR-TRN-44): the days each week with a
/// session of one category or type, over Trends' period, against a
/// days-a-week goal when there is one. Which one comes from the server's
/// starter file. 7D shows this week as a strip of its days. Tapping opens
/// its chart.
class GymAttendanceCard extends ConsumerWidget {
  const GymAttendanceCard({super.key});

  /// The days metric the card shows, and the name of what it counts; null
  /// until your categories load, or with none to show.
  static ({String metric, String name})? subject(WidgetRef ref) {
    final sessions = ref.watch(sessionCatalogProvider).value;
    final metric = sessions?.attendanceMetric;
    if (metric == null) return null;
    final of = sessionMetricOf(sessions, metric);
    if (of == null) return null;
    final name = of.type?.name ?? of.category.name;
    if (name == null) return null;
    return (metric: metric, name: name);
  }

  /// The card's figures, or null to leave it out: until they load, if they
  /// can't, and when there's nothing to show (no gym days in the period and
  /// no goal). Trends leaves the card out then, so it adds no gap.
  static GymAttendance? of(WidgetRef ref) {
    final range = ref.watch(trendRangeProvider);
    final today = DateUtils.dateOnly(ref.watch(currentDayProvider));
    final start = ref.watch(profileProvider).value?.weekStart;
    final weekStart = start == null
        ? DateTime.monday
        : ProfileResponseWeekStart.values.indexOf(start) + 1;
    final days = attendanceDays(range, today, weekStart: weekStart);
    final shown = subject(ref);
    if (shown == null) return null;
    final response = ref
        .watch(
          metricTrendProvider((
            metric: shown.metric,
            window: attendanceWindow(days),
          )),
        )
        .value;
    if (response == null || !(response.available ?? true)) return null;
    final gymDays = gymDaysIn(response.series ?? const []);
    final goal = attendanceGoal(
      GoalsSection.goalsOf(ref),
      shown.metric,
      sessions: ref.watch(sessionCatalogProvider).value,
    );
    if (gymDays.isEmpty && goal == null) return null;
    return (
      metric: shown.metric,
      name: shown.name,
      period: range.period,
      today: today,
      thisWeek: weekOf(today, weekStart: weekStart),
      gymDays: gymDays,
      weeks: attendanceWeeks(
        gymDays,
        first: days?.start,
        last: days?.end ?? today,
        weekStart: weekStart,
      ),
      goal: goal,
    );
  }

  /// What a screen reader says for the card.
  static String _summary(
    AppLocalizations l10n,
    String name, {
    required double? average,
    required int? soFar,
    required num? goal,
    required ({int goal, int hits, int weeks})? record,
  }) => [
    l10n.attendanceTitle(name),
    if (average != null) l10n.gymAverageA11y(StatsFormat.oneDp(average)),
    if (soFar != null)
      goal == null
          ? l10n.gymThisWeekA11y(soFar)
          : l10n.gymThisWeekGoalA11y(soFar, goal.round()),
    if (record != null)
      l10n.gymGoalHitA11y(record.goal, record.hits, record.weeks),
  ].join('. ');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final data = of(ref);
    if (data == null) return const SizedBox.shrink();
    final (
      :metric,
      :name,
      :period,
      :today,
      :thisWeek,
      :gymDays,
      :weeks,
      :goal,
    ) = data;

    final current = weeks.where((w) => w.start == thisWeek).firstOrNull;
    // Null when the period ends before this week (a custom range).
    final soFar = current?.days;
    final average = averagePerWeek(weeks);
    final full = [
      for (final w in weeks)
        if (w.full) w,
    ];
    final hits = goal == null ? 0 : full.where((w) => w.days >= goal).length;
    final strip = period == TrendPeriod.days7;
    // The goal hit, counted over the weeks that are over.
    final record = goal == null || strip || full.isEmpty
        ? null
        : (goal: goal.round(), hits: hits, weeks: full.length);
    final caption = [
      if (record != null)
        l10n.gymGoalHit(record.goal, record.hits, record.weeks),
      l10n.gymOneADay,
    ].join(' · ');
    final summary = _summary(
      l10n,
      name,
      average: strip ? null : average,
      soFar: soFar,
      goal: goal,
      record: record,
    );

    return GlassCard(
      child: Semantics(
        container: true,
        button: true,
        label: summary,
        excludeSemantics: true,
        child: InkWell(
          key: const ValueKey('trendsGymAttendance'),
          onTap: () => context.push(AppRoutes.trendsMetric(metric)),
          borderRadius: BorderRadius.circular(TokenRadius.chip),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              SectionLabel(l10n.attendanceTitle(name)),
              const SizedBox(height: TokenSpace.s10),
              _Figures(
                average: strip ? null : average,
                soFar: soFar,
                goal: goal,
              ),
              const SizedBox(height: TokenSpace.s14),
              if (strip)
                _WeekStrip(
                  start: thisWeek,
                  today: today,
                  gymDays: gymDays,
                  reached: goal != null && (soFar ?? 0) >= goal,
                )
              else
                SizedBox(
                  height: 150,
                  child: CustomPaint(
                    size: Size.infinite,
                    painter: AttendancePainter(
                      weeks: weeks,
                      goal: goal,
                      goalLabel: goal == null
                          ? null
                          : l10n.gymGoalLine(goal.round()),
                    ),
                  ),
                ),
              const SizedBox(height: TokenSpace.s8),
              Text(
                caption,
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// The average a week, and this week so far against the goal.
class _Figures extends StatelessWidget {
  const _Figures({
    required this.average,
    required this.soFar,
    required this.goal,
  });

  final double? average;
  final int? soFar;
  final num? goal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget figure(String value, String unit, String label, {Color? colour}) =>
        Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Row(
              crossAxisAlignment: CrossAxisAlignment.baseline,
              textBaseline: TextBaseline.alphabetic,
              children: [
                Text(value, style: TokenText.displayM.copyWith(color: colour)),
                const SizedBox(width: TokenSpace.s4),
                Text(
                  unit,
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
            ),
            Text(
              label,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        );
    final goal = this.goal;
    return Row(
      children: [
        if (average != null) ...[
          Expanded(
            child: figure(
              StatsFormat.oneDp(average),
              l10n.gymDaysAWeek,
              l10n.gymAverageFullWeeks,
            ),
          ),
        ],
        if (soFar case final soFar?)
          Expanded(
            child: figure(
              goal == null ? '$soFar' : l10n.gymOfGoal(soFar, goal.round()),
              l10n.gymDays(goal?.round() ?? soFar),
              l10n.gymThisWeekSoFar,
              colour: goal != null && soFar >= goal
                  ? TokenColors.statusGood
                  : null,
            ),
          ),
      ],
    );
  }
}

/// This week's days, with the gym days filled and today ringed.
class _WeekStrip extends StatelessWidget {
  const _WeekStrip({
    required this.start,
    required this.today,
    required this.gymDays,
    required this.reached,
  });

  final DateTime start;
  final DateTime today;
  final Set<DateTime> gymDays;
  final bool reached;

  @override
  Widget build(BuildContext context) {
    // One letter a day: M T W T F S S.
    final weekday = DateFormat('E', 'en_AU');
    final fill = reached ? TokenColors.statusGood : TokenColors.accentLight;
    return Row(
      children: [
        for (var i = 0; i < 7; i++)
          Expanded(
            child: Builder(
              builder: (context) {
                final day = DateTime(start.year, start.month, start.day + i);
                final went = gymDays.contains(day);
                final future = day.isAfter(today);
                return Column(
                  children: [
                    Text(
                      weekday.format(day).substring(0, 1),
                      style: TokenText.caption.copyWith(
                        color: day == today
                            ? TokenColors.textPrimary
                            : TokenColors.textMuted,
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s8),
                    Container(
                      width: 30,
                      height: 30,
                      decoration: BoxDecoration(
                        shape: BoxShape.circle,
                        color: went ? fill : null,
                        border: went
                            ? null
                            : Border.all(
                                color: day == today
                                    ? TokenColors.textPrimary
                                    : future
                                    ? TokenColors.borderGlass.withValues(
                                        alpha: 0.08,
                                      )
                                    : TokenColors.borderGlass,
                                width: day == today ? 1.5 : 1,
                              ),
                      ),
                      child: went
                          ? const Icon(
                              LucideIcons.check,
                              size: 18,
                              color: TokenColors.bgDeep,
                            )
                          : null,
                    ),
                  ],
                );
              },
            ),
          ),
      ],
    );
  }
}

/// A bar a week of gym days on a 0 to 7 scale. A week the period cuts short
/// (this one) is outlined. With a goal, it's a labelled reference line and
/// the weeks that reached it are `status.good`.
class AttendancePainter extends CustomPainter {
  AttendancePainter({required this.weeks, this.goal, this.goalLabel});

  final List<AttendanceWeek> weeks;
  final num? goal;
  final String? goalLabel;

  @override
  void paint(Canvas canvas, Size size) {
    if (weeks.isEmpty) return;
    const left = 18.0;
    const bottom = 18.0;
    const top = 14.0;
    final plot = Rect.fromLTRB(left, top, size.width, size.height - bottom);
    double y(num v) => plot.bottom - v / 7 * plot.height;

    final grid = Paint()..color = TokenColors.chartGrid;
    for (final v in const [0, 2, 4, 6]) {
      canvas.drawLine(Offset(plot.left, y(v)), Offset(plot.right, y(v)), grid);
      _label(canvas, '$v', Offset(plot.left - 6, y(v)), align: 1);
    }

    final n = weeks.length;
    final slot = plot.width / n;
    final numbers = n <= 14;
    for (var i = 0; i < n; i++) {
      _paintWeek(
        canvas,
        weeks[i],
        plot.left + slot * (i + 0.5),
        slot,
        y,
        numbers,
      );
    }
    if (goal case final goal?) _paintGoal(canvas, plot, y(goal), numbers);
    _paintDates(canvas, size, plot, slot);
  }

  /// A week's bar, solid when the week is over, and its count above it.
  void _paintWeek(
    Canvas canvas,
    AttendanceWeek week,
    double cx,
    double slot,
    double Function(num) y,
    bool numbers,
  ) {
    final barWidth = math.max(1.5, math.min(22.0, slot * 0.62));
    final goal = this.goal;
    final reached = goal != null && week.days >= goal;
    final colour = reached ? TokenColors.statusGood : TokenColors.accentLight;
    if (week.days > 0) {
      final rect = RRect.fromRectAndCorners(
        Rect.fromLTRB(cx - barWidth / 2, y(week.days), cx + barWidth / 2, y(0)),
        topLeft: Radius.circular(math.min(3, barWidth / 2)),
        topRight: Radius.circular(math.min(3, barWidth / 2)),
      );
      if (week.full) {
        canvas.drawRRect(rect, Paint()..color = colour);
      } else {
        canvas
          ..drawRRect(rect, Paint()..color = colour.withValues(alpha: 0.16))
          ..drawRRect(
            rect.deflate(0.6),
            Paint()
              ..style = PaintingStyle.stroke
              ..strokeWidth = 1.2
              ..color = colour,
          );
      }
    }
    if (numbers) {
      _label(
        canvas,
        '${week.days}',
        Offset(cx, y(week.days) - 7),
        align: 0.5,
        colour: week.days == 0 ? TokenColors.textMuted : colour,
      );
    }
  }

  /// The goal, dashed across, named where the bars have no numbers.
  void _paintGoal(Canvas canvas, Rect plot, double gy, bool numbers) {
    final dash = Paint()
      ..color = TokenColors.chartReference
      ..strokeWidth = 1;
    for (var x = plot.left; x < plot.right; x += 8) {
      canvas.drawLine(
        Offset(x, gy),
        Offset(math.min(x + 3, plot.right), gy),
        dash,
      );
    }
    if (goalLabel != null && !numbers) {
      _label(canvas, goalLabel!, Offset(plot.right, gy - 7), align: 1);
    }
  }

  /// Each week's start under its bar when they fit; else the first, the
  /// middle and the last.
  void _paintDates(Canvas canvas, Size size, Rect plot, double slot) {
    final n = weeks.length;
    final format = DateFormat('d MMM', 'en_AU');
    final labelled = n <= 6
        ? [for (var i = 0; i < n; i++) i]
        : [0, n ~/ 2, n - 1];
    for (final i in labelled) {
      final edge = n > 6 && (i == 0 || i == n - 1);
      _label(
        canvas,
        format.format(weeks[i].start),
        Offset(
          edge
              ? (i == 0 ? plot.left : plot.right)
              : plot.left + slot * (i + 0.5),
          size.height - 6,
        ),
        align: edge ? (i == 0 ? 0 : 1) : 0.5,
      );
    }
  }

  /// Text at [at], [align] 0 for its left edge there, 0.5 its centre and 1
  /// its right edge.
  static void _label(
    Canvas canvas,
    String text,
    Offset at, {
    double align = 0,
    Color colour = TokenColors.textMuted,
  }) {
    final painter = TextPainter(
      text: TextSpan(
        text: text,
        style: TokenText.caption.copyWith(fontSize: 10, color: colour),
      ),
      textDirection: TextDirection.ltr,
    )..layout();
    painter.paint(
      canvas,
      Offset(at.dx - painter.width * align, at.dy - painter.height / 2),
    );
  }

  @override
  bool shouldRepaint(AttendancePainter old) =>
      old.weeks != weeks || old.goal != goal || old.goalLabel != goalLabel;
}
