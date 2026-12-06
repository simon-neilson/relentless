part of 'goal_screen.dart';

// Goal page: the chart card, the at-this-rate line under it, and the corridor
// and milestone markers drawn on it.

/// The goal's chart (FR-GOAL-16): its metric over the range with the target
/// line, the pace corridor for a goal by a date, scrubbing, and the same
/// days a year earlier faintly behind where there's data for them.
class _GoalChartCard extends ConsumerStatefulWidget {
  const _GoalChartCard({
    required this.goal,
    required this.metric,
    required this.range,
  });

  final GoalProgress goal;
  final String metric;
  final GoalRange range;

  @override
  ConsumerState<_GoalChartCard> createState() => _GoalChartCardState();
}

class _GoalChartCardState extends ConsumerState<_GoalChartCard> {
  ChartPoint? _scrubbed;

  static final _day = DateFormat('d MMM', 'en_AU');

  static String _figure(double v) =>
      v.abs() >= 100 ? StatsFormat.whole(v) : StatsFormat.oneDp(v);

  static List<ChartPoint> _points(TrendResponse? t) => [
    for (final p in t?.series ?? const <TrendPoint>[])
      if (DateTime.tryParse(p.date ?? '') case final date?)
        ChartPoint(
          date: date,
          value: p.value?.toDouble(),
          trend: p.trend?.toDouble(),
          newLow: p.newLow,
          newHigh: p.newHigh,
        ),
  ];

  /// A weekly goal's figure for each week, worked out by the server by the
  /// goal's own rule (FR-GOAL-16). The week under way is its figure so far.
  static List<ChartPoint> _weeks(GoalChartWeeks w) => [
    for (final week in w.weeks)
      if (DateTime.tryParse(week.start ?? '') case final date?)
        ChartPoint(
          date: date,
          value: week.value?.toDouble(),
          soFar: week.underWay,
        ),
  ];

  /// A weekly goal's chart is a bar for each week; any other goal's is its
  /// metric's days.
  bool get _weekly =>
      widget.goal.cadence == GoalProgressCadence.weekly &&
      widget.goal.id != null;

  AsyncValue<TrendResponse> _trend(String window) =>
      ref.watch(metricTrendProvider((metric: widget.metric, window: window)));

  /// The chart's points over [window]: weeks or days.
  AsyncValue<List<ChartPoint>> _series(String window) => _weekly
      ? ref
            .watch(
              goalWeeksProvider((
                id: widget.goal.id!,
                date: apiDate(ref.watch(currentDayProvider)),
                window: window,
              )),
            )
            .whenData(_weeks)
      : _trend(window).whenData(_points);

  /// The same days (or weeks) a year earlier, where there's data for them.
  List<ChartPoint> _lastYear(List<ChartPoint> points) {
    final window = yearEarlierWindow(
      points.firstOrNull?.date,
      points.lastOrNull?.date,
    );
    if (window == null) return const [];
    return _series(window).value ?? const [];
  }

  /// The chart read out: the trend's latest and change, or this week so far.
  String _semantics(
    AppLocalizations l10n,
    TrendResponse? t,
    List<ChartPoint> points,
  ) => t == null
      ? l10n.goalWeeksChartSemantics(
          widget.goal.name ?? widget.metric,
          StatsFormat.inUnit(points.lastOrNull?.value, widget.goal.unit),
        )
      : l10n.metricChartSemantics(
          t.label ?? widget.metric,
          StatsFormat.inUnit(t.latest, t.unit),
          StatsFormat.change(t.change),
        );

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final goal = widget.goal;
    final series = _series(widget.range.window);
    final points = series.value;
    if (points == null) return _ChartWaiting(error: series.error);
    // The metric's trend, for a chart of days; null for a chart of weeks.
    final t = _weekly ? null : _trend(widget.range.window).value;
    final lastYear = _lastYear(points);
    final hasLastYear = lastYear.any((p) => p.value != null);
    final scrubbed = _scrubbed;
    // A deficit goal's figures are the balance flipped, so its target
    // doesn't sit on the balance's scale.
    final flipped = widget.metric == 'energy.balance';
    // The rate shown, carried on to the goal's date when the range reaches
    // it (Simon, 5 Dec 2026).
    final projection = flipped
        ? null
        : GoalProjection.of(goal, points, widget.range);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Text(
                _headline(l10n, scrubbed, weeks: t == null),
                key: const ValueKey('goalChartHeadline'),
                style: TokenText.caption.copyWith(color: TokenColors.textMuted),
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          GoalChart(
            key: ValueKey('goalChart-${widget.range.name}'),
            points: projection?.extend(points) ?? points,
            projection: projection?.line(
              l10n.goalAtThisRateLabel(_figure(projection.toValue)),
            ),
            bars: t == null || !widget.metric.endsWith('.trend'),
            reveal: true,
            format: _figure,
            formatDate: _day.format,
            colour: goalStatusColour(goal.status, goal.severity),
            target: flipped ? null : goal.target?.toDouble(),
            corridor: flipped ? const [] : goalCorridor(goal),
            markers: flipped ? const [] : milestoneMarkers(goal),
            comparison: hasLastYear ? lastYear : const [],
            labels: GoalChartLabels(
              newLow: l10n.chartNewLow,
              newHigh: l10n.chartNewHigh,
              comparison: hasLastYear ? l10n.goalPageLastYear : null,
              today: l10n.chartToday,
              readingAndTrend: l10n.chartReadingAndTrend,
            ),
            semanticsLabel: _semantics(l10n, t, points),
            onScrub: (p) => setState(() => _scrubbed = p),
          ),
          if (projection != null)
            _AtThisRate(
              goal: goal,
              projection: projection,
              unit: t?.unit ?? goal.unit ?? '',
              figure: _figure,
            ),
        ],
      ),
    );
  }
}

/// A goal's chart while its figures load, or why they couldn't.
class _ChartWaiting extends StatelessWidget {
  const _ChartWaiting({this.error});

  final Object? error;

  @override
  Widget build(BuildContext context) {
    final error = this.error;
    return GlassCard(
      child: SizedBox(
        height: 200,
        child: error != null
            ? Center(
                child: ErrorMessage(
                  ApiProblem.from(error).message(AppLocalizations.of(context)),
                ),
              )
            : const LoadingCentre(),
      ),
    );
  }
}

/// Over a goal's chart: what it shows, or the day or week being scrubbed and
/// its figure.
String _headline(
  AppLocalizations l10n,
  ChartPoint? scrubbed, {
  required bool weeks,
}) {
  if (scrubbed == null) {
    return weeks ? l10n.goalChartEachWeek : l10n.metricLatestTrend;
  }
  final day = _GoalChartCardState._day.format(scrubbed.date);
  final figure = _GoalChartCardState._figure(scrubbed.shown!);
  return weeks ? l10n.goalChartWeekOf(day, figure) : '$day · $figure';
}

/// Under a goal's chart: the key to its dashed line, and the rate in words,
/// with where it lands on the goal's date when the chart reaches it.
class _AtThisRate extends StatelessWidget {
  const _AtThisRate({
    required this.goal,
    required this.projection,
    required this.unit,
    required this.figure,
  });

  final GoalProgress goal;
  final GoalProjection projection;
  final String unit;
  final String Function(double) figure;

  static final _date = DateFormat('d MMM', 'en_AU');

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    final p = projection;
    final rate = StatsFormat.change(p.perWeek, places: 2);
    final target = goal.target?.toDouble();
    final start = (goal.start ?? goal.value)?.toDouble();
    final words = !p.reachesDate
        ? l10n.goalRateShown(
            rate,
            unit,
            _date.format(DateTime.parse(goal.due!)),
          )
        : [
            l10n.goalAtThisRate(
              rate,
              unit,
              figure(p.toValue),
              _date.format(p.to),
            ),
            if (target != null && start != null)
              p.lands(target, start)
                  ? l10n.goalAtThisRateReaches
                  : l10n.goalAtThisRateShort(
                      figure((p.toValue - target).abs()),
                      unit,
                      StatsFormat.change(goal.neededPerWeek, places: 2),
                    ),
          ].join(' ');
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              SizedBox(
                width: 18,
                child: CustomPaint(
                  painter: _DashKey(),
                  size: const Size(18, 2),
                ),
              ),
              const SizedBox(width: TokenSpace.s4),
              Text(
                p.reachesDate
                    ? l10n.goalKeyAtThisRate
                    : l10n.goalKeyStraightLine,
                style: muted,
              ),
            ],
          ),
          const SizedBox(height: TokenSpace.s8),
          Text(
            words,
            key: const ValueKey('goalAtThisRate'),
            style: TokenText.bodyS,
          ),
        ],
      ),
    );
  }
}

/// The dashed line's swatch in the key.
class _DashKey extends CustomPainter {
  @override
  void paint(Canvas canvas, Size size) {
    final paint = Paint()
      ..color = TokenColors.textPrimary
      ..strokeWidth = 2;
    for (var x = 0.0; x < size.width; x += 8) {
      canvas.drawLine(
        Offset(x, size.height / 2),
        Offset(x + 5 > size.width ? size.width : x + 5, size.height / 2),
        paint,
      );
    }
  }

  @override
  bool shouldRepaint(_DashKey old) => false;
}

/// The pace corridor for a goal by a date (FR-GOAL-16), from today to its
/// date: at today it spans where the goal is and where the pace line says
/// it should be, and it closes on the target on the day. Empty for any
/// other goal, or one with nothing to go on.
List<CorridorPoint> goalCorridor(GoalProgress goal) {
  // With milestones, the corridor runs to the next one (FR-GOAL-20).
  final next = nextMilestone(goal);
  final due = DateTime.tryParse(next?.due ?? goal.due ?? '');
  final to = DateTime.tryParse(goal.periodTo ?? '');
  final target = (next?.value ?? goal.target)?.toDouble();
  final value = goal.value?.toDouble();
  final expected = goal.expected?.toDouble() ?? value;
  if (goal.cadence != GoalProgressCadence.byDate ||
      due == null ||
      to == null ||
      target == null ||
      value == null ||
      expected == null ||
      !due.isAfter(to)) {
    return const [];
  }
  return [
    (
      date: to,
      low: value < expected ? value : expected,
      high: value < expected ? expected : value,
    ),
    (date: due, low: target, high: target),
  ];
}

/// Each milestone on the line to the target, numbered (FR-GOAL-20). The goal
/// itself, the last, has the target line already.
List<ChartMarker> milestoneMarkers(GoalProgress goal) => [
  for (final m in goal.milestones?.items ?? const <GoalMilestone>[])
    if (!(m.last))
      if ((DateTime.tryParse(m.due ?? ''), m.value) case (
        final date?,
        final value,
      ))
        (
          date: date,
          value: value.toDouble(),
          label: m.state == GoalMilestoneState.reached
              ? '✓${m.number}'
              : '${m.number}',
        ),
];
