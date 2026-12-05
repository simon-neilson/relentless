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
          newLow: p.newLow ?? false,
          newHigh: p.newHigh ?? false,
        ),
  ];

  /// The same days a year earlier, where there's data for them.
  List<ChartPoint> _lastYear(List<ChartPoint> points) {
    final window = yearEarlierWindow(
      points.firstOrNull?.date,
      points.lastOrNull?.date,
    );
    if (window == null) return const [];
    return _points(
      ref
          .watch(metricTrendProvider((metric: widget.metric, window: window)))
          .value,
    );
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final goal = widget.goal;
    final trend = ref.watch(
      metricTrendProvider((metric: widget.metric, window: widget.range.window)),
    );
    final t = trend.value;
    if (t == null) {
      return GlassCard(
        child: SizedBox(
          height: 200,
          child: trend.hasError
              ? Center(
                  child: ErrorMessage(
                    ApiProblem.from(trend.error!).message(l10n),
                  ),
                )
              : const Center(child: CircularProgressIndicator()),
        ),
      );
    }
    final points = _points(t);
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
                scrubbed == null
                    ? l10n.metricLatestTrend
                    : '${_day.format(scrubbed.date)} · ${_figure(scrubbed.shown!)}',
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
            bars: !widget.metric.endsWith('.trend'),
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
            semanticsLabel: l10n.metricChartSemantics(
              t.label ?? widget.metric,
              StatsFormat.inUnit(t.latest, t.unit),
              StatsFormat.change(t.change),
            ),
            onScrub: (p) => setState(() => _scrubbed = p),
          ),
          if (projection != null)
            _AtThisRate(
              goal: goal,
              projection: projection,
              unit: t.unit ?? goal.unit ?? '',
              figure: _figure,
            ),
        ],
      ),
    );
  }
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
    if (!(m.last ?? false))
      if ((DateTime.tryParse(m.due ?? ''), m.value) case (
        final date?,
        final value?,
      ))
        (
          date: date,
          value: value.toDouble(),
          label: m.state == GoalMilestoneState.reached
              ? '✓${m.number}'
              : '${m.number}',
        ),
];
