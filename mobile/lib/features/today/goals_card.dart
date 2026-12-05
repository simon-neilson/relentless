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
import '../../ui/goal_bar.dart';
import '../../ui/motion.dart';
import '../../ui/section_label.dart';
import '../../ui/streak_chip.dart';
import '../goals/goal_changes.dart';
import '../shell/goals_layout.dart';
import '../stats/stats_format.dart';
import 'goal_hero.dart';
import 'goals_data.dart';
import 'milestones.dart';
import '../stats/metric_states.dart';

/// Your goals on Today (FR-GOAL-05): the goal hero with the ring, the count
/// and Today's line, then one row per goal, in your order, each with its
/// status, its figure and a bar. A by-date goal's bar has a tick where the
/// pace line is today. A habit has a Tick button. Tapping a row opens how
/// it's going: when it started, the pace, what's still needed, the last 7
/// periods, and the goal's chart in Trends. On the day's first open the hero
/// and rows rise in, once (DESIGN.md §4).
class GoalsCard extends StatelessWidget {
  const GoalsCard({
    super.key,
    required this.goals,
    required this.date,
    this.openGoal,
    this.line,
    this.isToday = true,
    this.reveal = false,
    this.changedFirst = false,
  });

  final List<GoalProgress> goals;

  /// Moves a goal with something new on the day to the top, marked with
  /// what happened (FR-TRD-15), in the Goals layout.
  final bool changedFirst;

  /// Today's line, in the hero (FR-GOAL-13); null for none.
  final TodayLine? line;

  /// The goal whose detail starts open, if any.
  final String? openGoal;

  /// The day shown, as the API writes it.
  final String date;

  /// Whether the day shown is today, for the hero's words.
  final bool isToday;

  /// Plays the first-open entrance.
  final bool reveal;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final card = GlassCard(
      child: Column(
        key: const ValueKey('goalsCard'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              SectionLabel(l10n.goalsTitle),
              const Spacer(),
              if (goals.isNotEmpty)
                IconButton(
                  key: const ValueKey('editGoals'),
                  tooltip: l10n.goalsEdit,
                  icon: const Icon(
                    LucideIcons.pencil,
                    size: 16,
                    color: TokenColors.textMuted,
                  ),
                  // Goals can live in any of Your coach's sections, so the
                  // pencil opens them all.
                  onPressed: () => context.push(AppRoutes.yourCoach),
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
          for (final (i, goal)
              in (changedFirst ? changedFirstOf(goals, date) : goals)
                  .indexed) ...[
            if (i > 0)
              Container(
                height: 1,
                margin: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
                color: TokenColors.borderGlass.withValues(alpha: 0.4),
              ),
            if (changedFirst)
              if (goalChange(goal, date) case final change?)
                Padding(
                  padding: const EdgeInsets.only(top: TokenSpace.s4),
                  child: Text(
                    goalChangeLabel(l10n, change).toUpperCase(),
                    key: ValueKey('goalChange-${goal.id}'),
                    style: TokenText.caption.copyWith(
                      color: switch (change) {
                        GoalChange.slipped => TokenColors.statusBehind,
                        _ => TokenColors.statusGood,
                      },
                    ),
                  ),
                ),
            GoalRow(
              key: ValueKey('goal-${goal.id}'),
              goal: goal,
              date: date,
              initiallyOpen: goal.id != null && goal.id == openGoal,
              reveal: reveal,
            ),
          ],
        ],
      ),
    );
    if (goals.isEmpty) return card;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        RiseIn(
          play: reveal,
          child: GoalHero(
            goals: goals,
            line: line,
            isToday: isToday,
            reveal: reveal,
          ),
        ),
        const SizedBox(height: TokenSpace.s14),
        RiseIn(play: reveal, index: 1, child: card),
      ],
    );
  }
}

/// Done or on track.
bool goalIsGood(GoalProgressStatus? status) =>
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

/// A goal's status in a word. A goal waiting for its metric's first data
/// says so rather than No data (FR-MET-07), and one judged on the day's
/// deficit while weigh-ins are few says so too (FR-GOAL-04, D75).
String goalStatusLabel(
  AppLocalizations l10n,
  GoalProgressStatus? status, {
  GoalProgressSource? source,
  bool onDeficit = false,
  String? toGo,
}) => source?.hold == GoalProgressSourceHold.waitingForData
    ? l10n.goalStatusWaiting
    : onDeficit
    ? l10n.goalStatusOnDeficit(goalStatusLabel(l10n, status, toGo: toGo))
    : switch (status) {
        GoalProgressStatus.toGo when toGo != null => l10n.goalStatusAmountToGo(
          toGo,
        ),
        GoalProgressStatus.done => l10n.goalStatusDone,
        GoalProgressStatus.onTrack => l10n.goalStatusOnTrack,
        GoalProgressStatus.behind => l10n.goalStatusBehind,
        GoalProgressStatus.offTrack => l10n.goalStatusOffTrack,
        GoalProgressStatus.toGo => l10n.goalStatusToGo,
        GoalProgressStatus.tooEarly => l10n.goalStatusTooEarly,
        GoalProgressStatus.paused => l10n.goalStatusPaused,
        GoalProgressStatus.noData || null => l10n.goalStatusNoData,
      };

/// A goal's status in words, as [goalStatusLabel], with how much is left
/// while its day or week is open: "1 to go", "41 g to go".
String goalProgressLabel(AppLocalizations l10n, GoalProgress goal) =>
    goalStatusLabel(
      l10n,
      goal.status,
      source: goal.source,
      onDeficit: goal.onDeficit ?? false,
      toGo: goalToGo(goal),
    );

/// How much a goal still needs while its period is open, in words: a count
/// of sessions, times, days or workouts on its own ("1"), any other measure
/// with its unit ("41 g"). Null when the goal isn't [GoalProgressStatus.toGo]
/// or nothing is left.
String? goalToGo(GoalProgress goal) {
  final target = goal.target?.toDouble();
  if (goal.status != GoalProgressStatus.toGo || target == null) return null;
  final left = target - (goal.value?.toDouble() ?? 0);
  final unit = goal.unit ?? '';
  final amount = goalAmount(left, unit);
  if (left <= 0 || amount == '0') return null;
  const counts = {'sessions', 'times', 'days', 'workouts'};
  return unit.isEmpty || counts.contains(unit) ? amount : '$amount $unit';
}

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

/// A goal's unit for [amount]: a counted unit is singular for exactly one,
/// "1 session", and every other unit stays as the goal has it.
String goalUnit(num? amount, String unit) {
  const singular = {
    'sessions': 'session',
    'times': 'time',
    'days': 'day',
    'steps': 'step',
    'workouts': 'workout',
  };
  // These units are shown in whole numbers, so one is whatever rounds to 1.
  final one = amount != null && amount.round() == 1;
  return one ? singular[unit] ?? unit : unit;
}

/// The line under a goal's name: its figure for the period, in words.
String goalFigure(AppLocalizations l10n, GoalProgress goal) {
  if (goal.kind == GoalProgressKind.habit) return _habitFigure(l10n, goal);
  final held = _heldFigure(l10n, goal);
  if (held != null) return held;
  if (goal.status == GoalProgressStatus.paused) return l10n.goalFigurePaused;
  final metric = goal.metric;
  if (metric == null) return l10n.goalFigureNotMeasured;
  final value = goal.value;
  if (value == null) return _noValueFigure(l10n, metric);
  return _valueFigure(l10n, goal, metric, value);
}

String _habitFigure(AppLocalizations l10n, GoalProgress goal) {
  if (goal.cadence == GoalProgressCadence.weekly) {
    final target = goalAmount(goal.target, goal.unit ?? '');
    return l10n.goalHabitWeek((goal.value ?? 0).round(), target);
  }
  if (goal.ticked ?? false) return l10n.goalHabitTicked(goal.streak ?? 1);
  return goal.status == GoalProgressStatus.offTrack
      ? l10n.goalHabitMissed
      : l10n.goalHabitNotYet;
}

/// A goal held by its metric's source (FR-MET-07), or null.
String? _heldFigure(AppLocalizations l10n, GoalProgress goal) {
  if (goal.source case GoalProgressSource(:final hold?, metric: final view?)) {
    if (hold == GoalProgressSourceHold.waitingForData) {
      return l10n.goalFigureWaiting(metricNoSourceLine(l10n, view));
    }
    if (hold == GoalProgressSourceHold.paused) {
      return l10n.goalFigureSourcePaused(view.label ?? view.metric ?? '');
    }
  }
  return null;
}

/// A level read from a trend has no data without a reading in its period.
String _noValueFigure(AppLocalizations l10n, String metric) {
  if (metric == 'weight.trend') return l10n.goalFigureNoWeighIn;
  return metric.endsWith('.trend')
      ? l10n.goalFigureNoReading
      : l10n.goalFigureNoData;
}

String _valueFigure(
  AppLocalizations l10n,
  GoalProgress goal,
  String metric,
  num value,
) {
  final unit = goal.unit ?? '';
  final target = goalAmount(goal.target, unit);
  final shown = goalAmount(value, unit);
  if (goal.cadence == GoalProgressCadence.ongoing &&
      goal.status == GoalProgressStatus.tooEarly) {
    return metric == 'weight.trend'
        ? l10n.goalFigureFewWeighIns(shown, unit)
        : l10n.goalFigureFewReadings(shown, unit);
  }
  return switch (goal.cadence) {
    GoalProgressCadence.weekly => l10n.goalFigureWeek(shown, target, unit),
    GoalProgressCadence.monthly => l10n.goalFigureMonth(shown, target, unit),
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
    this.reveal = false,
    this.compact = false,
  });

  final GoalProgress goal;
  final String date;

  /// Leaves out the words under the name and tightens the spacing, for a
  /// small sample such as the welcome tour's.
  final bool compact;

  /// Opens with its detail showing.
  final bool initiallyOpen;

  /// Fills its bar from empty, for the day's first open.
  final bool reveal;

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
    final habit = goal.kind == GoalProgressKind.habit;
    final ticked = _ticking ?? goal.ticked ?? false;
    final noAnimation = MediaQuery.of(context).disableAnimations;
    final name = goal.name ?? '';
    final figure = milestoneFigure(l10n, goal) ?? goalFigure(l10n, goal);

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
                  _statusLabel(l10n, goal),
                  ?milestoneLead(l10n, goal),
                  figure,
                ].join(', '),
                child: InkWell(
                  // In the Goals layout a goal opens its page (FR-GOAL-16).
                  onTap: ref.watch(goalsLayoutProvider) && goal.id != null
                      ? () => context.push(AppRoutes.goal(goal.id!))
                      : () => setState(() => _open = !_open),
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                  child: ConstrainedBox(
                    constraints: const BoxConstraints(
                      minHeight: TokenLayout.minTouchTarget,
                    ),
                    child: ExcludeSemantics(
                      child: _summary(l10n, goal, figure),
                    ),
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

  String _statusLabel(AppLocalizations l10n, GoalProgress goal) =>
      goalProgressLabel(l10n, goal);

  /// The row's name, figure, bar and status, which a tap opens.
  Widget _summary(AppLocalizations l10n, GoalProgress goal, String figure) {
    final colour = goalStatusColour(goal.status, goal.severity);
    final habit = goal.kind == GoalProgressKind.habit;
    final right = habit ? null : _HeadlineFigure.forGoal(l10n, goal);
    return Padding(
      padding: EdgeInsets.symmetric(
        vertical: widget.compact ? TokenSpace.s4 : TokenSpace.s8,
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          // INTEGRATION(goals): a goal with something new carries its label
          // above its name (New low, Slipped to behind, Back on track,
          // Reached) once the API says what changed (FR-TRD-15).
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(child: _nameAndFigure(l10n, goal, right, figure)),
              if (right != null) ...[
                const SizedBox(width: TokenSpace.s8),
                right,
              ],
            ],
          ),
          if (!habit) ...[
            const SizedBox(height: TokenSpace.s10),
            _progress(goal, colour),
          ],
          const SizedBox(height: TokenSpace.s8),
          _statusRow(l10n, goal, colour),
        ],
      ),
    );
  }

  Widget _nameAndFigure(
    AppLocalizations l10n,
    GoalProgress goal,
    _HeadlineFigure? right,
    String figure,
  ) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Text(
        goal.name ?? '',
        style: TokenText.body.copyWith(fontWeight: FontWeight.w600),
        maxLines: 2,
        overflow: TextOverflow.ellipsis,
      ),
      if (!widget.compact) ...[
        const SizedBox(height: 2),
        if (milestoneLead(l10n, goal) case final lead?)
          Text(
            lead,
            key: const ValueKey('milestoneLead'),
            style: TokenText.caption.copyWith(color: TokenColors.textPrimary),
          ),
        Text(
          right?.target ?? figure,
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
      ],
    ],
  );

  Widget _progress(GoalProgress goal, Color colour) {
    if (goal.milestones != null) {
      return MilestoneTrack(goal: goal, colour: colour);
    }
    return GoalBar(
      progress: (goal.progress ?? 0).toDouble(),
      colour: colour,
      pace: paceShare(goal),
      mood: goalIsGood(goal.status) ? MotionMood.win : MotionMood.soft,
      reveal: widget.reveal,
    );
  }

  Widget _statusRow(AppLocalizations l10n, GoalProgress goal, Color colour) {
    final cadence = goal.cadence;
    return Row(
      children: [
        _StatusPill(label: _statusLabel(l10n, goal), colour: colour),
        if (goal.source case GoalProgressSource(
          hold: GoalProgressSourceHold.late2,
          metric: final view?,
        )) ...[
          const SizedBox(width: TokenSpace.s8),
          MetricLateBadge(
            key: ValueKey('goalLate-${goal.id}'),
            size: 18,
            onTap: () => showMetricStateSheet(
              context,
              view,
              hub: ref.read(metricHubProvider),
            ),
          ),
        ],
        const Spacer(),
        if (cadence == GoalProgressCadence.daily ||
            cadence == GoalProgressCadence.weekly)
          StreakChip(
            count: goal.streak ?? 0,
            unit: cadence == GoalProgressCadence.weekly
                ? StreakUnit.weeks
                : StreakUnit.days,
          ),
      ],
    );
  }
}

/// A goal's figure on the right of its row, for a goal counted by the day
/// or week: the figure in Title with "/ target" muted, moving from what it
/// showed last. Its [target] goes under the goal's name in words.
class _HeadlineFigure extends StatelessWidget {
  const _HeadlineFigure({
    required this.value,
    required this.unit,
    required this.of,
    required this.target,
  });

  final num value;
  final String unit;
  final String of;
  final String target;

  /// Null for a goal that isn't counted by the day or week, or has nothing
  /// to show yet: its row says it in words instead.
  static _HeadlineFigure? forGoal(AppLocalizations l10n, GoalProgress goal) {
    final value = goal.value;
    final goalTarget = goal.target;
    if (value == null ||
        goalTarget == null ||
        goal.status == GoalProgressStatus.paused) {
      return null;
    }
    final unit = goal.unit ?? '';
    final target = goalAmount(goalTarget, unit);
    final words = switch (goal.cadence) {
      GoalProgressCadence.daily => l10n.goalTargetDay(target, unit),
      GoalProgressCadence.weekly => l10n.goalTargetWeek(target, unit),
      GoalProgressCadence.monthly => l10n.goalTargetMonth(target, unit),
      _ => null,
    };
    if (words == null) return null;
    return _HeadlineFigure(
      value: value,
      unit: unit,
      of: l10n.goalFigureOf(target),
      // A goal with no unit leaves no gap.
      target: words.replaceAll('  ', ' '),
    );
  }

  @override
  Widget build(BuildContext context) {
    return Row(
      mainAxisSize: MainAxisSize.min,
      crossAxisAlignment: CrossAxisAlignment.baseline,
      textBaseline: TextBaseline.alphabetic,
      children: [
        AnimatedFigure(
          value: value,
          format: (v) => goalAmount(v, unit),
          style: TokenText.title,
        ),
        const SizedBox(width: TokenSpace.s4),
        Text(of, style: TokenText.bodyS.copyWith(color: TokenColors.textMuted)),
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
        if (_ongoingLevel(goal) && !goalIsGood(goal.status))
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
        _links(context, l10n),
      ],
    );
  }

  Widget _links(BuildContext context, AppLocalizations l10n) => Wrap(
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
  );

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
      GoalProgressCadence.weekly ||
      GoalProgressCadence.monthly => _weeklyRows(l10n, goal),
      _ => const <(String, String)>[],
    },
    if (goal.judgedTo != null) (l10n.goalJudgedTo, _date(goal.judgedTo)),
    // A goal made of several, such as a budget's limits (FR-MON-11).
    for (final part in goal.parts ?? const <GoalPart>[])
      (
        part.name ?? '',
        [
          '${goalAmount(part.value, goal.unit ?? '')} '
              '${l10n.goalFigureOf(_amount(goal, part.target))}',
          goalStatusLabel(
            l10n,
            part.status == null
                ? null
                : GoalProgressStatus.fromJson(part.status!.value),
          ),
        ].join(' · '),
      ),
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
