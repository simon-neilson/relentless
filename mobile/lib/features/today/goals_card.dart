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

part 'goals_card_detail.dart';
part 'goals_card_words.dart';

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
      pace: goal.paceShare?.toDouble(),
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
    // The server decides which goals show "3 / 5" (showsCount).
    if (goal.showsCount != true || value == null || goalTarget == null) {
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
