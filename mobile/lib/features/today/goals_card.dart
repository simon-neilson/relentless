import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/stats_format.dart';
import 'goals_data.dart';
import 'goals_line.dart';
import 'milestones.dart';

/// Your goals on Today (FR-GOAL-05): one compact row per goal, in your order,
/// each with its status, its figure and a bar. A by-date goal's bar has a
/// tick where the pace line is today. A habit has a Tick button. Tapping a
/// row opens how it's going: when it started, the pace, what's still needed,
/// the last 7 periods, and the goal's chart in Trends.
class GoalsCard extends StatelessWidget {
  const GoalsCard({
    super.key,
    required this.goals,
    required this.date,
    this.openGoal,
    this.line,
  });

  final List<GoalProgress> goals;

  /// Today's line, under the goals (FR-GOAL-13); null for none.
  final TodayLine? line;

  /// The goal whose detail starts open, if any.
  final String? openGoal;

  /// The day shown, as the API writes it.
  final String date;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final good = goals.where((g) => _good(g.status)).length;
    final said = goals.isEmpty ? null : goalsLineText(l10n, line);
    final section = goals
        .map((g) => g.sectionId)
        .whereType<String>()
        .firstOrNull;
    return GlassCard(
      child: Column(
        key: const ValueKey('goalsCard'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              SectionLabel(l10n.goalsTitle),
              const Spacer(),
              if (goals.isNotEmpty)
                Text(
                  l10n.goalsOnTrack(good, goals.length),
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
              if (section != null)
                IconButton(
                  key: const ValueKey('editGoals'),
                  tooltip: l10n.goalsEdit,
                  icon: const Icon(
                    LucideIcons.pencil,
                    size: 16,
                    color: TokenColors.textMuted,
                  ),
                  onPressed: () =>
                      context.push(AppRoutes.coachSection(section)),
                ),
            ],
          ),
          if (goals.isEmpty) ...[
            const SizedBox(height: TokenSpace.s10),
            Text(
              l10n.goalsEmpty,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            ),
            const SizedBox(height: TokenSpace.s8),
            TextButton(
              onPressed: () => context.push(AppRoutes.yourCoach),
              child: Text(l10n.goalsSetUp),
            ),
          ],
          for (final goal in goals) ...[
            const SizedBox(height: TokenSpace.s12),
            GoalRow(
              key: ValueKey('goal-${goal.id}'),
              goal: goal,
              date: date,
              initiallyOpen: goal.id != null && goal.id == openGoal,
            ),
          ],
          // INTEGRATION(goals): each figure in the line opens its Show the
          // working (FR-GOAL-13, FR-TRD-06) once goals have their sheet.
          if (said != null && said.isNotEmpty) ...[
            const SizedBox(height: TokenSpace.s16),
            Text(
              said,
              key: const ValueKey('goalsLine'),
              style: TokenText.bodyS,
            ),
          ],
        ],
      ),
    );
  }
}

bool _good(GoalProgressStatus? status) =>
    status == GoalProgressStatus.done || status == GoalProgressStatus.onTrack;

/// A status's colour (DESIGN.md §2): good when on track, running from
/// behind's amber to off track's red by how far off it is, muted otherwise.
Color goalStatusColour(GoalProgressStatus? status, num? severity) =>
    switch (status) {
      GoalProgressStatus.done ||
      GoalProgressStatus.onTrack => TokenColors.statusGood,
      GoalProgressStatus.behind || GoalProgressStatus.offTrack => Color.lerp(
        TokenColors.statusBehind,
        TokenColors.statusError,
        (severity ?? 0).toDouble().clamp(0, 1),
      )!,
      _ => TokenColors.textMuted,
    };

String goalStatusLabel(AppLocalizations l10n, GoalProgressStatus? status) =>
    switch (status) {
      GoalProgressStatus.done => l10n.goalStatusDone,
      GoalProgressStatus.onTrack => l10n.goalStatusOnTrack,
      GoalProgressStatus.behind => l10n.goalStatusBehind,
      GoalProgressStatus.offTrack => l10n.goalStatusOffTrack,
      GoalProgressStatus.toGo => l10n.goalStatusToGo,
      GoalProgressStatus.tooEarly => l10n.goalStatusTooEarly,
      GoalProgressStatus.paused => l10n.goalStatusPaused,
      GoalProgressStatus.noData || null => l10n.goalStatusNoData,
    };

/// A goal's figure: whole numbers for counts and grams, one decimal place
/// for kg, cm and the rest.
String goalAmount(num? value, String unit) =>
    const {
      'sessions',
      'times',
      'days',
      'g',
      'kcal',
      'steps',
      'workouts',
      'min',
    }.contains(unit)
    ? StatsFormat.whole(value)
    : StatsFormat.oneDp(value);

/// The line under a goal's name: its figure for the period, in words.
String goalFigure(AppLocalizations l10n, GoalProgress goal) {
  final unit = goal.unit ?? '';
  final target = goalAmount(goal.target, unit);
  if (goal.kind == GoalProgressKind.habit) {
    if (goal.cadence == GoalProgressCadence.weekly) {
      return l10n.goalHabitWeek((goal.value ?? 0).round(), target);
    }
    if (goal.ticked ?? false) return l10n.goalHabitTicked(goal.streak ?? 1);
    return goal.status == GoalProgressStatus.offTrack
        ? l10n.goalHabitMissed
        : l10n.goalHabitNotYet;
  }
  if (goal.status == GoalProgressStatus.paused) return l10n.goalFigurePaused;
  final metric = goal.metric;
  if (metric == null) return l10n.goalFigureNotMeasured;
  final weight = metric == 'weight.trend';
  final value = goal.value;
  if (value == null) {
    // A level read from a trend has no data without a reading in its period.
    if (weight) return l10n.goalFigureNoWeighIn;
    return metric.endsWith('.trend')
        ? l10n.goalFigureNoReading
        : l10n.goalFigureNoData;
  }
  final shown = goalAmount(value, unit);
  if (goal.cadence == GoalProgressCadence.ongoing &&
      goal.status == GoalProgressStatus.tooEarly) {
    return weight
        ? l10n.goalFigureFewWeighIns(shown, unit)
        : l10n.goalFigureFewReadings(shown, unit);
  }
  return switch (goal.cadence) {
    GoalProgressCadence.weekly => l10n.goalFigureWeek(shown, target, unit),
    GoalProgressCadence.byDate => l10n.goalFigureByDate(
      shown,
      unit,
      StatsFormat.percent((goal.progress ?? 0).clamp(0, 1)),
    ),
    GoalProgressCadence.ongoing => l10n.goalFigureOngoing(shown, unit),
    _ => l10n.goalFigureDay(shown, target, unit),
  };
}

/// Where a by-date goal's pace line is today, as a share of the way from the
/// start to the target; null for any other goal.
double? paceShare(GoalProgress goal) {
  final start = goal.start;
  final expected = goal.expected;
  final target = goal.target;
  if (goal.cadence != GoalProgressCadence.byDate ||
      start == null ||
      expected == null ||
      target == null ||
      target == start) {
    return null;
  }
  return ((expected - start) / (target - start)).toDouble().clamp(0, 1);
}

/// One goal, compact, opening to its detail on a tap.
class GoalRow extends ConsumerStatefulWidget {
  const GoalRow({
    super.key,
    required this.goal,
    required this.date,
    this.initiallyOpen = false,
  });

  final GoalProgress goal;
  final String date;

  /// Opens with its detail showing.
  final bool initiallyOpen;

  @override
  ConsumerState<GoalRow> createState() => _GoalRowState();
}

class _GoalRowState extends ConsumerState<GoalRow> {
  late bool _open = widget.initiallyOpen;

  @override
  void didUpdateWidget(GoalRow old) {
    super.didUpdateWidget(old);
    if (widget.initiallyOpen && !old.initiallyOpen) _open = true;
  }

  /// The tick as it is until the server's answer comes back.
  bool? _ticking;

  Future<void> _tick(bool done) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    unawaited(HapticFeedback.selectionClick());
    setState(() => _ticking = done);
    try {
      await tickHabit(
        ref,
        goalId: widget.goal.id!,
        date: widget.date,
        done: done,
      );
    } on Object {
      messenger.showSnackBar(SnackBar(content: Text(l10n.goalTickFailed)));
    } finally {
      if (mounted) setState(() => _ticking = null);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final goal = widget.goal;
    final colour = goalStatusColour(goal.status, goal.severity);
    final habit = goal.kind == GoalProgressKind.habit;
    final ticked = _ticking ?? goal.ticked ?? false;
    final noAnimation = MediaQuery.of(context).disableAnimations;
    final name = goal.name ?? '';
    final figure = milestoneFigure(l10n, goal) ?? goalFigure(l10n, goal);

    final summary = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                name,
                style: TokenText.body,
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
            ),
            const SizedBox(width: TokenSpace.s8),
            _StatusPill(
              label: goalStatusLabel(l10n, goal.status),
              colour: colour,
            ),
          ],
        ),
        const SizedBox(height: TokenSpace.s4),
        if (milestoneLead(l10n, goal) case final lead?)
          Text(
            lead,
            key: const ValueKey('milestoneLead'),
            style: TokenText.caption.copyWith(color: TokenColors.textPrimary),
          ),
        Text(
          figure,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s8),
        if (goal.milestones != null)
          MilestoneTrack(goal: goal, colour: colour)
        else
          GoalBar(
            progress: (goal.progress ?? 0).toDouble(),
            colour: colour,
            pace: paceShare(goal),
          ),
      ],
    );

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          crossAxisAlignment: CrossAxisAlignment.center,
          children: [
            Expanded(
              child: Semantics(
                container: true,
                button: true,
                expanded: _open,
                label: [
                  name,
                  goalStatusLabel(l10n, goal.status),
                  ?milestoneLead(l10n, goal),
                  figure,
                ].join(', '),
                child: InkWell(
                  onTap: () => setState(() => _open = !_open),
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(
                      minHeight: TokenLayout.minTouchTarget,
                    ),
                    child: ExcludeSemantics(child: summary),
                  ),
                ),
              ),
            ),
            if (habit && goal.id != null) ...[
              const SizedBox(width: TokenSpace.s10),
              _TickButton(
                ticked: ticked,
                busy: _ticking != null,
                label: ticked
                    ? l10n.goalUntickA11y(name)
                    : l10n.goalTickA11y(name),
                onTap: () => _tick(!ticked),
              ),
            ],
          ],
        ),
        AnimatedSize(
          duration: noAnimation ? Duration.zero : TokenMotion.base,
          curve: TokenMotion.ease,
          alignment: Alignment.topCenter,
          child: _open
              ? Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s10),
                  child: GoalDetail(goal: goal),
                )
              : const SizedBox(width: double.infinity),
        ),
      ],
    );
  }
}

class _StatusPill extends StatelessWidget {
  const _StatusPill({required this.label, required this.colour});

  final String label;
  final Color colour;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s8,
        vertical: 2,
      ),
      decoration: BoxDecoration(
        color: colour.withValues(alpha: 0.16),
        borderRadius: BorderRadius.circular(TokenRadius.pill),
      ),
      child: Text(label, style: TokenText.caption.copyWith(color: colour)),
    );
  }
}

/// A goal's bar: how full it is, in its status colour, with the pace line's
/// tick for a by-date goal.
class GoalBar extends StatelessWidget {
  const GoalBar({
    super.key,
    required this.progress,
    required this.colour,
    this.pace,
  });

  final double progress;
  final Color colour;

  /// Where the pace line is today, 0 to 1; null for none.
  final double? pace;

  static const double _height = 6;
  static const double _tickHeight = 14;

  @override
  Widget build(BuildContext context) {
    final fill = progress.clamp(0.0, 1.0);
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        return SizedBox(
          height: _tickHeight,
          child: Stack(
            clipBehavior: Clip.none,
            alignment: Alignment.centerLeft,
            children: [
              Container(
                height: _height,
                decoration: BoxDecoration(
                  color: TokenColors.surfaceTrack,
                  borderRadius: BorderRadius.circular(_height / 2),
                ),
              ),
              AnimatedContainer(
                duration: MediaQuery.of(context).disableAnimations
                    ? Duration.zero
                    : TokenMotion.slow,
                curve: TokenMotion.ease,
                width: fill <= 0 ? 0 : (width * fill).clamp(_height, width),
                height: _height,
                decoration: BoxDecoration(
                  color: colour,
                  borderRadius: BorderRadius.circular(_height / 2),
                ),
              ),
              if (pace case final at?)
                Positioned(
                  key: const ValueKey('goalPaceTick'),
                  left: (width * at - 1).clamp(0, width - 2),
                  child: Container(
                    width: 2,
                    height: _tickHeight,
                    decoration: BoxDecoration(
                      color: TokenColors.textPrimary,
                      border: Border.all(color: TokenColors.bgDeep, width: 0.5),
                    ),
                  ),
                ),
            ],
          ),
        );
      },
    );
  }
}

class _TickButton extends StatelessWidget {
  const _TickButton({
    required this.ticked,
    required this.busy,
    required this.label,
    required this.onTap,
  });

  final bool ticked;
  final bool busy;
  final String label;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final colour = ticked ? TokenColors.statusGood : TokenColors.accentLight;
    return Semantics(
      button: true,
      toggled: ticked,
      label: label,
      excludeSemantics: true,
      child: InkWell(
        key: const ValueKey('goalTick'),
        onTap: busy ? null : onTap,
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        child: Container(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
            minWidth: 72,
          ),
          padding: const EdgeInsets.symmetric(horizontal: TokenSpace.s12),
          alignment: Alignment.center,
          decoration: BoxDecoration(
            color: ticked
                ? TokenColors.statusGood.withValues(alpha: 0.16)
                : TokenColors.surfacePill,
            border: Border.all(color: colour.withValues(alpha: 0.6)),
            borderRadius: BorderRadius.circular(TokenRadius.pill),
          ),
          child: Row(
            mainAxisSize: MainAxisSize.min,
            children: [
              Icon(
                ticked ? LucideIcons.check : LucideIcons.circle,
                size: 16,
                color: colour,
              ),
              const SizedBox(width: TokenSpace.s4),
              Text(
                ticked ? l10n.goalTicked : l10n.goalTick,
                style: TokenText.bodyS.copyWith(color: colour),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// How a goal is going, opened from its row: the goal in words, when it
/// started and the pace, what's still needed, the last periods, and Trends.
class GoalDetail extends StatelessWidget {
  const GoalDetail({super.key, required this.goal});

  final GoalProgress goal;

  static final _day = DateFormat('d MMM');

  static String _date(String? text) =>
      text == null ? StatsFormat.missing : _day.format(ApiDate.parse(text));

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final history = goal.history ?? const <GoalProgressHistoryItem>[];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        for (final (label, value) in rows(l10n, goal))
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Row(
              children: [
                Text(
                  label,
                  style: TokenText.caption.copyWith(
                    color: TokenColors.textMuted,
                  ),
                ),
                const Spacer(),
                Text(value, style: TokenText.bodyS),
              ],
            ),
          ),
        if (_ongoingLevel(goal) && !_good(goal.status))
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Text(
              l10n.goalNoDateHint,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
        if (goal.milestones != null)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: MilestoneDetail(goal: goal),
          )
        else if (history.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: _GoalHistory(goal: goal, history: history),
          ),
        if (goal.actions?.isNotEmpty ?? false) GoalActions(goal: goal),
        Wrap(
          spacing: TokenSpace.s8,
          children: [
            if (goal.milestones != null || (goal.canBreakDown ?? false))
              Consumer(
                builder: (context, ref, _) => TextButton(
                  key: const ValueKey('goalMilestones'),
                  onPressed: () => openMilestones(context, ref, goal),
                  child: Text(
                    goal.milestones != null
                        ? l10n.milestoneChange
                        : l10n.milestoneBreakDown,
                  ),
                ),
              ),
            if (goal.sectionId case final section?)
              TextButton(
                key: const ValueKey('editGoal'),
                onPressed: () => context.push(AppRoutes.coachSection(section)),
                child: Text(l10n.goalEdit),
              ),
            if (goal.metric case final metric?)
              TextButton(
                onPressed: () => context.push(AppRoutes.trendsMetric(metric)),
                child: Text(l10n.goalSeeTrends),
              ),
          ],
        ),
      ],
    );
  }

  /// An ongoing goal for a measurement, judged by which way it's heading.
  static bool _ongoingLevel(GoalProgress goal) =>
      goal.cadence == GoalProgressCadence.ongoing &&
      goal.kind == GoalProgressKind.measured &&
      (goal.start != null || goal.recentChange != null);

  /// The detail's lines, label and value: the goal in words, then what its
  /// cadence says about how it's going.
  static List<(String, String)> rows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) => [
    ?_targetRow(l10n, goal),
    ...MilestoneDetail.rows(l10n, goal),
    ...switch (goal.cadence) {
      GoalProgressCadence.byDate => _byDateRows(l10n, goal),
      _ when _ongoingLevel(goal) => _ongoingRows(l10n, goal),
      GoalProgressCadence.weekly => _weeklyRows(l10n, goal),
      _ => const <(String, String)>[],
    },
  ];

  /// The goal in words, less its name, which the row already shows.
  static (String, String)? _targetRow(
    AppLocalizations l10n,
    GoalProgress goal,
  ) {
    final summary = goal.summary;
    if (summary == null || summary.isEmpty) return null;
    final prefix = '${goal.name}: ';
    final aim = summary.startsWith(prefix)
        ? summary.substring(prefix.length)
        : summary;
    return (
      l10n.goalTarget,
      [aim, if (goal.due != null) l10n.goalDue(_date(goal.due))].join(' · '),
    );
  }

  static String _amount(GoalProgress goal, num? v) {
    final unit = goal.unit ?? '';
    return '${goalAmount(v, unit)} $unit'.trim();
  }

  /// By a date: where it started, the pace line today, and what's needed.
  static List<(String, String)> _byDateRows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) {
    final unit = goal.unit ?? '';
    return [
      (
        l10n.goalStarted,
        '${_date(goal.startedOn)} · ${_amount(goal, goal.start)}',
      ),
      if (goal.expected case final expected?)
        (l10n.goalPaceToday, _pace(l10n, goal, expected)),
      if (goal.neededPerWeek case final needed?)
        (
          l10n.goalNeeded,
          l10n.goalPerWeek('${StatsFormat.change(needed)} $unit'.trim()),
        ),
    ];
  }

  /// The pace line today, and how far ahead or behind it the goal is.
  static String _pace(AppLocalizations l10n, GoalProgress goal, num expected) {
    final pace = _amount(goal, expected);
    final value = goal.value;
    if (value == null) return pace;
    final losing = (goal.target ?? 0) < (goal.start ?? 0);
    final gap = value - expected;
    if (gap == 0) return pace;
    final ahead = losing ? gap < 0 : gap > 0;
    final by = _amount(goal, gap.abs());
    return '$pace · ${ahead ? l10n.goalAhead(by) : l10n.goalBehindBy(by)}';
  }

  /// Ongoing: where it started, and the last two weeks' change.
  static List<(String, String)> _ongoingRows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) => [
    if (goal.start != null)
      (
        l10n.goalStarted,
        '${_date(goal.startedOn)} · ${_amount(goal, goal.start)}',
      ),
    if (goal.recentChange case final change?)
      (
        l10n.goalLastTwoWeeks,
        '${StatsFormat.change(change)} ${goal.unit ?? ''}'.trim(),
      ),
  ];

  /// Weekly: the period, and for a measurement the pace so far.
  static List<(String, String)> _weeklyRows(
    AppLocalizations l10n,
    GoalProgress goal,
  ) => [
    (l10n.goalPeriod, '${_date(goal.periodFrom)} – ${_date(goal.periodTo)}'),
    if (goal.expected case final expected?
        when goal.kind != GoalProgressKind.habit)
      (l10n.goalPace, _amount(goal, expected)),
  ];
}

/// The last periods as dots, said aloud as how many were on track.
class _GoalHistory extends StatelessWidget {
  const _GoalHistory({required this.goal, required this.history});

  final GoalProgress goal;
  final List<GoalProgressHistoryItem> history;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final done = history
        .where(
          (s) =>
              s == GoalProgressHistoryItem.done ||
              s == GoalProgressHistoryItem.onTrack,
        )
        .length;
    return Semantics(
      label: l10n.goalHistoryA11y(done, history.length),
      excludeSemantics: true,
      child: Row(
        children: [
          Text(
            goal.cadence == GoalProgressCadence.daily
                ? l10n.goalLastDays(history.length)
                : l10n.goalLastWeeks(history.length),
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const Spacer(),
          for (final status in history) ...[
            const SizedBox(width: TokenSpace.s4),
            Container(
              width: 10,
              height: 10,
              decoration: BoxDecoration(
                shape: BoxShape.circle,
                color: goalStatusColour(
                  GoalProgressStatus.fromJson(status.value),
                  status == GoalProgressHistoryItem.behind ? 0 : 1,
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
