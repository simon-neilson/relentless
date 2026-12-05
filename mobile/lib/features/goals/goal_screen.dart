import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/goal_bar.dart';
import '../../ui/goal_chart.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../../ui/segmented.dart';
import '../stats/stats_format.dart';
import '../today/goals_card.dart';
import '../today/milestones.dart';
import '../today/today_data.dart';
import '../trends/goals_section.dart';
import '../trends/trends_data.dart';
import 'goal_page_data.dart';
import 'goal_projection.dart';

/// A goal's page (FR-GOAL-16), in the Goals layout (D51): the headline, its
/// chart, what's moving with it (FR-GOAL-17), the figures, the coach and
/// Edit. Opening it writes nothing with AI.
class GoalScreen extends ConsumerStatefulWidget {
  const GoalScreen({super.key, required this.goalId});

  final String goalId;

  @override
  ConsumerState<GoalScreen> createState() => _GoalScreenState();
}

class _GoalScreenState extends ConsumerState<GoalScreen> {
  GoalRange _range = GoalRange.quarter;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final date = apiDate(ref.watch(currentDayProvider));
    final query = (id: widget.goalId, date: date);
    final page = ref.watch(goalPageProvider(query));
    final goal = page.value?.goal;
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          backgroundColor: Colors.transparent,
          title: Text(goal?.name ?? l10n.goalsTitle, style: TokenText.title),
        ),
        body: ListView(
          key: const ValueKey('goalPage'),
          padding: const EdgeInsets.fromLTRB(
            TokenLayout.screenPaddingX,
            TokenSpace.s8,
            TokenLayout.screenPaddingX,
            TokenSpace.s24,
          ).clearSystemBar(context),
          children: switch (page) {
            AsyncData(:final value) when value.goal != null => _content(
              l10n,
              value.goal!,
              value.moving ?? const [],
            ),
            AsyncError(:final error) => [
              ErrorMessage(ApiProblem.from(error).message(l10n)),
              TextButton(
                onPressed: () => ref.invalidate(goalPageProvider(query)),
                child: Text(l10n.tryAgain),
              ),
            ],
            _ => [const Center(child: CircularProgressIndicator())],
          },
        ),
      ),
    );
  }

  List<Widget> _content(
    AppLocalizations l10n,
    GoalProgress goal,
    List<MovingFigure> moving,
  ) {
    const gap = SizedBox(height: TokenLayout.cardGap);
    final habit = goal.kind == GoalProgressKind.habit;
    final metric = goal.metric;
    return [
      _Headline(goal: goal),
      GoalActions(goal: goal),
      gap,
      if (habit)
        _HabitStrip(goal: goal)
      else if (metric != null) ...[
        Segmented<GoalRange>(
          semanticLabel: l10n.periodLabel,
          segments: [
            for (final range in GoalRange.values)
              (range, goalRangeLabel(l10n, range)),
          ],
          selected: _range,
          onSelected: (range) => setState(() => _range = range),
        ),
        const SizedBox(height: TokenSpace.s8),
        _GoalChartCard(goal: goal, metric: metric, range: _range),
      ],
      gap,
      _MovingWith(moving: moving),
      gap,
      _Figures(goal: goal),
      if (goal.milestones != null || (goal.canBreakDown ?? false)) ...[
        gap,
        _Milestones(goal: goal),
      ],
      gap,
      _CoachAndEdit(goal: goal),
    ];
  }
}

/// The 1M, 3M, 6M, 1Y and All chips.
String goalRangeLabel(AppLocalizations l10n, GoalRange range) =>
    switch (range) {
      GoalRange.month => l10n.goalRange1m,
      GoalRange.quarter => l10n.goalRange3m,
      GoalRange.half => l10n.goalRange6m,
      GoalRange.year => l10n.goalRange1y,
      GoalRange.all => l10n.periodAll,
    };

/// The headline: the goal's figure in the largest type on the screen, with
/// chips for its status and its target, and its bar.
class _Headline extends StatelessWidget {
  const _Headline({required this.goal});

  final GoalProgress goal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final unit = goal.unit ?? '';
    final colour = goalStatusColour(goal.status, goal.severity);
    final habit = goal.kind == GoalProgressKind.habit;
    final figure = habit
        ? '${goal.streak ?? 0}'
        : goal.value == null
        ? StatsFormat.missing
        : goalAmount(goal.value, unit);
    final shownUnit = habit ? l10n.goalPageStreakUnit : unit;
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Semantics(
            container: true,
            label: [
              '$figure $shownUnit'.trim(),
              goalStatusLabel(
                l10n,
                goal.status,
                source: goal.source,
                onDeficit: goal.onDeficit ?? false,
              ),
            ].join(', '),
            excludeSemantics: true,
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.baseline,
              textBaseline: TextBaseline.alphabetic,
              children: [
                Text(
                  figure,
                  key: const ValueKey('goalPageFigure'),
                  style: TokenText.displayHero,
                ),
                if (shownUnit.isNotEmpty) ...[
                  const SizedBox(width: TokenSpace.s4),
                  Text(
                    shownUnit,
                    style: TokenText.body.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ],
            ),
          ),
          const SizedBox(height: TokenSpace.s8),
          Wrap(
            spacing: TokenSpace.s8,
            runSpacing: TokenSpace.s8,
            children: [
              _Chip(
                label: goalStatusLabel(
                  l10n,
                  goal.status,
                  source: goal.source,
                  onDeficit: goal.onDeficit ?? false,
                ),
                colour: colour,
              ),
              if (goal.target != null && !habit)
                _Chip(
                  label: l10n.goalPageTargetChip(
                    '${goalAmount(goal.target, unit)} $unit'.trim(),
                  ),
                  colour: TokenColors.textMuted,
                ),
            ],
          ),
          if (!habit && goal.progress != null) ...[
            const SizedBox(height: TokenSpace.s12),
            GoalBar(
              progress: goal.progress!.toDouble(),
              colour: colour,
              pace: paceShare(goal),
            ),
          ],
          const SizedBox(height: TokenSpace.s8),
          Text(
            goalFigure(l10n, goal),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }
}

class _Chip extends StatelessWidget {
  const _Chip({required this.label, required this.colour});

  final String label;
  final Color colour;

  @override
  Widget build(BuildContext context) => Container(
    padding: const EdgeInsets.symmetric(
      horizontal: TokenSpace.s10,
      vertical: TokenSpace.s4,
    ),
    decoration: BoxDecoration(
      border: Border.all(color: colour.withValues(alpha: 0.6)),
      borderRadius: BorderRadius.circular(TokenRadius.chip),
    ),
    child: Text(label, style: TokenText.caption.copyWith(color: colour)),
  );
}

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

/// The milestones as a list, each with its figure, date and how it went,
/// and Change milestones; or Break into milestones for a goal that
/// qualifies (FR-GOAL-20, FR-GOAL-21).
class _Milestones extends ConsumerWidget {
  const _Milestones({required this.goal});

  final GoalProgress goal;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final has = goal.milestones != null;
    return GlassCard(
      child: Column(
        key: const ValueKey('goalMilestonesList'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.milestonesLabel),
          const SizedBox(height: TokenSpace.s8),
          if (has) MilestoneDetail(goal: goal),
          TextButton(
            key: const ValueKey('goalPageMilestones'),
            onPressed: () => openMilestones(context, ref, goal),
            child: Text(has ? l10n.milestoneChange : l10n.milestoneBreakDown),
          ),
        ],
      ),
    );
  }
}

/// What's moving with it (FR-GOAL-17): each related figure as a line of
/// words, a short bar from the middle and a verdict.
class _MovingWith extends StatelessWidget {
  const _MovingWith({required this.moving});

  final List<MovingFigure> moving;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        key: const ValueKey('goalMovingWith'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.goalPageMovingWith),
          const SizedBox(height: TokenSpace.s8),
          if (moving.isEmpty)
            Text(
              l10n.goalPageMovingNone,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
          for (final figure in moving) _MovingRow(figure: figure),
        ],
      ),
    );
  }
}

class _MovingRow extends StatelessWidget {
  const _MovingRow({required this.figure});

  final MovingFigure figure;

  static String _amount(num? v, String unit) =>
      '${(v ?? 0).abs() >= 100 ? StatsFormat.whole(v) : StatsFormat.oneDp(v)} $unit'
          .trim();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final unit = figure.unit ?? '';
    final (verdict, colour) = switch (figure.verdict) {
      MovingFigureVerdict.helping => (
        l10n.goalPageHelping,
        TokenColors.statusGood,
      ),
      MovingFigureVerdict.watch => (
        l10n.goalPageWatch,
        TokenColors.statusBehind,
      ),
      _ => (l10n.goalPageUsual, TokenColors.textMuted),
    };
    final words = l10n.goalPageMovingLine(
      _amount(figure.recent, unit),
      _amount(figure.usual, unit),
    );
    final label = figure.label ?? figure.metric ?? '';
    return Semantics(
      container: true,
      label: '$label, $words, $verdict',
      excludeSemantics: true,
      child: Padding(
        padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
        child: Row(
          children: [
            Expanded(
              flex: 5,
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(label, style: TokenText.body),
                  Text(
                    words,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: TokenSpace.s8),
            Expanded(
              flex: 2,
              child: _MiddleBar(
                size: (figure.size ?? 0).toDouble(),
                colour: colour,
              ),
            ),
            const SizedBox(width: TokenSpace.s8),
            SizedBox(
              width: 64,
              child: Text(
                verdict,
                textAlign: TextAlign.end,
                style: TokenText.caption.copyWith(color: colour),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// A short bar from the middle: right for helping, left for against, as
/// long as the move is big against your usual spread (FR-GOAL-17).
class _MiddleBar extends StatelessWidget {
  const _MiddleBar({required this.size, required this.colour});

  final double size;
  final Color colour;

  @override
  Widget build(BuildContext context) => LayoutBuilder(
    builder: (context, constraints) {
      final half = constraints.maxWidth / 2;
      final length = (size.abs().clamp(0, 1) * half).toDouble();
      return SizedBox(
        height: 8,
        child: Stack(
          children: [
            Positioned.fill(
              child: DecoratedBox(
                decoration: BoxDecoration(
                  color: TokenColors.borderGlass,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
            ),
            Positioned(
              left: size >= 0 ? half : half - length,
              width: length,
              top: 0,
              bottom: 0,
              child: DecoratedBox(
                decoration: BoxDecoration(
                  color: colour,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
            ),
            Positioned(
              left: half - 0.5,
              width: 1,
              top: 0,
              bottom: 0,
              child: const ColoredBox(color: TokenColors.textMuted),
            ),
          ],
        ),
      );
    },
  );
}

/// The figures (FR-GOAL-16): the same lines as the goal's detail on Today.
class _Figures extends StatelessWidget {
  const _Figures({required this.goal});

  final GoalProgress goal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final (:hits, :total) = goalHits(goal);
    final rows = [
      ...GoalDetail.rows(l10n, goal),
      if (total > 0) (l10n.goalPageHitRate, l10n.goalPageHits(hits, total)),
    ];
    if (rows.isEmpty) return const SizedBox.shrink();
    // INTEGRATION(goal-page): each figure opens Show the working (FR-TRD-06).
    return GlassCard(
      child: Column(
        key: const ValueKey('goalFigures'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.goalPageFigures),
          const SizedBox(height: TokenSpace.s8),
          for (final (label, value) in rows)
            Padding(
              padding: const EdgeInsets.only(bottom: TokenSpace.s4),
              child: Row(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    label,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  const SizedBox(width: TokenSpace.s12),
                  Expanded(
                    child: Text(
                      value,
                      textAlign: TextAlign.end,
                      style: TokenText.bodyS,
                    ),
                  ),
                ],
              ),
            ),
        ],
      ),
    );
  }
}

/// A habit's ticked and missed periods, in place of the line.
class _HabitStrip extends StatelessWidget {
  const _HabitStrip({required this.goal});

  final GoalProgress goal;

  @override
  Widget build(BuildContext context) {
    final strip = goalStrip(goal);
    return GlassCard(
      child: Row(
        key: const ValueKey('goalHabitStrip'),
        children: [
          for (final (i, status) in strip.indexed) ...[
            if (i > 0) const SizedBox(width: TokenSpace.s4),
            Expanded(
              child: Container(
                height: 24,
                decoration: BoxDecoration(
                  color: goalIsGood(status)
                      ? TokenColors.statusGood
                      : status == GoalProgressStatus.offTrack
                      ? TokenColors.statusError.withValues(alpha: 0.5)
                      : null,
                  border: Border.all(color: TokenColors.borderGlass),
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

/// The coach and Edit: Ask about this goal opens Coach with the goal in
/// view, and Edit opens it in Your coach.
class _CoachAndEdit extends ConsumerWidget {
  const _CoachAndEdit({required this.goal});

  final GoalProgress goal;

  static final _day = DateFormat('d MMM', 'en_AU');

  /// Pauses the goal, or resumes it, asking first whether to move its dates
  /// back by the days it was paused (FR-GOAL-22).
  Future<void> _pause(BuildContext context, WidgetRef ref, bool pause) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final id = goal.id;
    if (id == null) return;
    var shift = false;
    final pausedOn = DateTime.tryParse(goal.pausedOn ?? '');
    final today = ref.read(currentDayProvider);
    final days = pausedOn == null ? 0 : today.difference(pausedOn).inDays;
    if (!pause && days > 0 && goal.cadence == GoalProgressCadence.byDate) {
      final answer = await showDialog<bool>(
        context: context,
        builder: (context) => AlertDialog(
          title: Text(l10n.goalResumeTitle),
          content: Text(l10n.goalResumeBody(days)),
          actions: [
            TextButton(
              key: const ValueKey('goalResumeKeep'),
              onPressed: () => Navigator.of(context).pop(false),
              child: Text(l10n.goalResumeKeep),
            ),
            FilledButton(
              key: const ValueKey('goalResumeShift'),
              onPressed: () => Navigator.of(context).pop(true),
              child: Text(l10n.goalResumeShift),
            ),
          ],
        ),
      );
      if (answer == null) return;
      shift = answer;
    }
    try {
      await setGoalPaused(ref, id, paused: pause, shift: shift);
      messenger.showSnackBar(
        SnackBar(content: Text(pause ? l10n.goalPaused : l10n.goalResumed)),
      );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final name = goal.name ?? '';
    final paused = goal.pausedOn != null;
    // INTEGRATION(goal-page): the goal's line from today's briefing above
    // Ask, once the briefing names lines by goal (FR-GOAL-16 step 5).
    return Wrap(
      spacing: TokenSpace.s8,
      runSpacing: TokenSpace.s8,
      children: [
        FilledButton.tonal(
          key: const ValueKey('goalAsk'),
          onPressed: () =>
              context.push(AppRoutes.coachAsk(l10n.goalPageAskQuestion(name))),
          child: Text(l10n.goalPageAsk),
        ),
        if (goal.sectionId case final section?)
          TextButton(
            key: const ValueKey('goalPageEdit'),
            onPressed: () => context.push(AppRoutes.coachSection(section)),
            child: Text(l10n.goalEdit),
          ),
        TextButton(
          key: ValueKey(paused ? 'goalResume' : 'goalPause'),
          onPressed: () => _pause(context, ref, !paused),
          child: Text(paused ? l10n.goalActionResume : l10n.goalActionPause),
        ),
        TextButton(
          key: const ValueKey('goalRetire'),
          onPressed: () async {
            await answerGoal(
              context,
              ref,
              goal,
              GoalProgressActionsItem.retire,
            );
            if (context.mounted) context.pop();
          },
          child: Text(l10n.goalActionRetire),
        ),
        if (goal.pausedOn case final since?)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: Text(
              l10n.goalPausedSince(_day.format(ApiDate.parse(since))),
              key: const ValueKey('goalPausedSince'),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
      ],
    );
  }
}
