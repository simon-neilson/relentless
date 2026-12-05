import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../api/api_providers.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/gradient_button.dart';
import '../../ui/segmented.dart';
import '../stats/stats_format.dart';
import 'goals_card.dart';
import 'goals_data.dart';

part 'milestones_editing.dart';

/// Milestones on the way to a long goal (FR-GOAL-18 to FR-GOAL-20): the
/// track on its row, the lines in its detail, and the sheet that plans them.

final _day = DateFormat('d MMM');

String _date(String? text) =>
    text == null ? StatsFormat.missing : _day.format(ApiDate.parse(text));

String _amount(num? v, String unit) => '${goalAmount(v, unit)} $unit'.trim();

/// The next milestone, if the goal has one still to reach.
GoalMilestone? nextMilestone(GoalProgress goal) {
  final m = goal.milestones;
  final next = m?.next;
  if (m == null || next == null) return null;
  for (final item in m.items ?? const <GoalMilestone>[]) {
    if (item.number == next) return item;
  }
  return null;
}

/// A goal row's lead with milestones: "Milestone 2 of 6".
String? milestoneLead(AppLocalizations l10n, GoalProgress goal) {
  final m = goal.milestones;
  final next = nextMilestone(goal);
  if (m == null) return null;
  if (next == null) return l10n.milestoneAllReached;
  return l10n.milestoneOf(next.number ?? 0, m.count ?? 0);
}

/// The figure against the next milestone: "101.9 → 101.7 kg by 29 Jan".
String? milestoneFigure(AppLocalizations l10n, GoalProgress goal) {
  final next = nextMilestone(goal);
  if (next == null) return null;
  final unit = goal.unit ?? '';
  final value = goal.value;
  final target = goalAmount(next.value, unit);
  if (value == null) {
    return l10n.milestoneFigureNoValue(target, unit, _date(next.due));
  }
  return l10n.milestoneFigure(
    goalAmount(value, unit),
    target,
    unit,
    _date(next.due),
  );
}

/// The whole goal as a track: a segment per milestone, filled once reached,
/// an outline once its date passed, and the next one filling in the goal's
/// status colour with a light leading edge.
class MilestoneTrack extends StatelessWidget {
  const MilestoneTrack({super.key, required this.goal, required this.colour});

  final GoalProgress goal;
  final Color colour;

  static const double height = 10;
  static const double _gap = 3;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final m = goal.milestones;
    final items = m?.items ?? const <GoalMilestone>[];
    if (items.isEmpty) return const SizedBox.shrink();
    final progress = (m?.nextProgress ?? 0).toDouble().clamp(0.0, 1.0);
    final noAnimation = MediaQuery.of(context).disableAnimations;
    return Semantics(
      label: l10n.milestoneTrackA11y(m?.reached ?? 0, m?.count ?? items.length),
      child: ExcludeSemantics(
        child: SizedBox(
          height: height,
          child: Row(
            children: [
              for (final (i, item) in items.indexed) ...[
                if (i > 0) const SizedBox(width: _gap),
                Expanded(
                  child: _Segment(
                    key: ValueKey('milestoneSegment${item.number}'),
                    state: item.state,
                    fill: item.state == GoalMilestoneState.next ? progress : 0,
                    colour: colour,
                    animate: !noAnimation,
                  ),
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

class _Segment extends StatelessWidget {
  const _Segment({
    super.key,
    required this.state,
    required this.fill,
    required this.colour,
    required this.animate,
  });

  final GoalMilestoneState? state;
  final double fill;
  final Color colour;
  final bool animate;

  @override
  Widget build(BuildContext context) {
    const radius = BorderRadius.all(Radius.circular(MilestoneTrack.height / 2));
    return switch (state) {
      GoalMilestoneState.reached => Container(
        decoration: const BoxDecoration(
          color: TokenColors.statusGood,
          borderRadius: radius,
        ),
      ),
      GoalMilestoneState.passed => Container(
        decoration: BoxDecoration(
          borderRadius: radius,
          border: Border.all(color: TokenColors.textMuted, width: 1),
        ),
      ),
      _ => LayoutBuilder(
        builder: (context, constraints) {
          final width = constraints.maxWidth * fill;
          return Stack(
            children: [
              Container(
                decoration: const BoxDecoration(
                  color: TokenColors.surfaceTrack,
                  borderRadius: radius,
                ),
              ),
              if (fill > 0)
                AnimatedContainer(
                  duration: animate ? TokenMotion.slow : Duration.zero,
                  curve: TokenMotion.ease,
                  width: width.clamp(
                    MilestoneTrack.height,
                    constraints.maxWidth,
                  ),
                  decoration: BoxDecoration(
                    color: colour,
                    borderRadius: radius,
                    border: const Border(
                      right: BorderSide(
                        color: TokenColors.textPrimary,
                        width: 2,
                      ),
                    ),
                  ),
                ),
            ],
          );
        },
      ),
    };
  }
}

/// The detail's lines for a goal with milestones: the next one, what's left,
/// how many are reached, then each milestone and how it went.
class MilestoneDetail extends StatelessWidget {
  const MilestoneDetail({super.key, required this.goal});

  final GoalProgress goal;

  /// The label and value lines, for the detail's table.
  static List<(String, String)> rows(AppLocalizations l10n, GoalProgress goal) {
    final m = goal.milestones;
    if (m == null) return const [];
    final unit = goal.unit ?? '';
    final next = nextMilestone(goal);
    return [
      if (next != null)
        (
          l10n.milestoneNext,
          [
            l10n.milestoneNextValue(_amount(next.value, unit), _date(next.due)),
            if (m.toGo case final toGo?)
              l10n.milestoneToGo(_amount(toGo, unit)),
          ].join(' · '),
        ),
      if (m.nextNeededPerWeek case final needed? when next != null)
        (
          l10n.milestoneNeeded,
          l10n.goalPerWeek('${StatsFormat.change(needed)} $unit'.trim()),
        ),
      (
        l10n.milestonesLabel,
        l10n.milestonesReached(m.reached ?? 0, m.count ?? 0),
      ),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final unit = goal.unit ?? '';
    final items = goal.milestones?.items ?? const <GoalMilestone>[];
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        for (final item in items)
          Padding(
            key: ValueKey('milestoneLine${item.number}'),
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Row(
              children: [
                _Dot(state: item.state),
                const SizedBox(width: TokenSpace.s8),
                Expanded(
                  child: Text(
                    item.last ?? false
                        ? '${l10n.milestoneTheGoal} · ${_amount(item.value, unit)}'
                        : l10n.milestoneNextValue(
                            _amount(item.value, unit),
                            _date(item.due),
                          ),
                    style: TokenText.bodyS,
                  ),
                ),
                Text(
                  _state(l10n, item),
                  style: TokenText.caption.copyWith(
                    color: item.state == GoalMilestoneState.reached
                        ? TokenColors.statusGood
                        : TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
      ],
    );
  }

  static String _state(AppLocalizations l10n, GoalMilestone item) {
    final early = item.daysEarly ?? 0;
    return switch (item.state) {
      GoalMilestoneState.reached when early < 0 => l10n.milestoneReachedLate(
        _date(item.reachedOn),
        -early,
      ),
      GoalMilestoneState.reached => l10n.milestoneReachedEarly(
        _date(item.reachedOn),
        early,
      ),
      GoalMilestoneState.passed => l10n.milestonePassed,
      GoalMilestoneState.next => l10n.milestoneIsNext,
      _ => item.last ?? false ? _date(item.due) : l10n.milestoneToCome,
    };
  }
}

class _Dot extends StatelessWidget {
  const _Dot({required this.state});

  final GoalMilestoneState? state;

  @override
  Widget build(BuildContext context) {
    final reached = state == GoalMilestoneState.reached;
    final next = state == GoalMilestoneState.next;
    return Container(
      width: 10,
      height: 10,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: reached ? TokenColors.statusGood : null,
        border: reached
            ? null
            : Border.all(
                color: next ? TokenColors.textPrimary : TokenColors.textMuted,
                width: next ? 2 : 1,
              ),
      ),
    );
  }
}

/// What's waiting on the person's answer for a goal (FR-GOAL-22): Keep,
/// Raise or Retire once it's reached; Move the date, Keep it going or Retire
/// once its date passed; Re-plan once a milestone's date went by.
class GoalActions extends ConsumerWidget {
  const GoalActions({super.key, required this.goal});

  final GoalProgress goal;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final actions = goal.actions ?? const <GoalProgressActionsItem>[];
    if (actions.isEmpty) return const SizedBox.shrink();
    final prompt = switch (actions.first) {
      GoalProgressActionsItem.keep => l10n.goalReachedPrompt,
      GoalProgressActionsItem.moveDate => l10n.goalDatePassedPrompt,
      _ => l10n.goalReplanPrompt,
    };
    return Padding(
      padding: const EdgeInsets.only(top: TokenSpace.s8),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            prompt,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          Wrap(
            spacing: TokenSpace.s8,
            children: [
              for (final action in actions)
                TextButton(
                  key: ValueKey('goalAction-${action.value}'),
                  onPressed: () => answerGoal(context, ref, goal, action),
                  child: Text(label(l10n, action)),
                ),
            ],
          ),
        ],
      ),
    );
  }

  /// An answer's words on its button.
  static String label(AppLocalizations l10n, GoalProgressActionsItem a) =>
      switch (a) {
        GoalProgressActionsItem.keep => l10n.goalActionKeep,
        GoalProgressActionsItem.raise => l10n.goalActionRaise,
        GoalProgressActionsItem.retire => l10n.goalActionRetire,
        GoalProgressActionsItem.moveDate => l10n.goalActionMoveDate,
        GoalProgressActionsItem.keepGoing => l10n.goalActionKeepGoing,
        GoalProgressActionsItem.replan => l10n.goalActionReplan,
        GoalProgressActionsItem.reactivate => l10n.goalMakeActive,
        GoalProgressActionsItem.pause => l10n.goalActionPause,
        GoalProgressActionsItem.resume => l10n.goalActionResume,
      };
}

/// Answers a goal at a turn in its life, asking first for a new target or
/// date where the answer needs one. Retiring can be undone.
Future<void> answerGoal(
  BuildContext context,
  WidgetRef ref,
  GoalProgress goal,
  GoalProgressActionsItem action,
) async {
  final l10n = AppLocalizations.of(context);
  final messenger = ScaffoldMessenger.of(context);
  final id = goal.id;
  if (id == null) return;
  num? target;
  String? due;
  if (action == GoalProgressActionsItem.raise) {
    final raised = await _askRaise(context, goal);
    if (raised == null) return;
    (target, due) = raised;
  } else if (action == GoalProgressActionsItem.moveDate) {
    final picked = await showDatePicker(
      context: context,
      initialDate: DateTime.now().add(const Duration(days: 84)),
      firstDate: DateTime.now().add(const Duration(days: 14)),
      lastDate: DateTime.now().add(const Duration(days: 800)),
    );
    if (picked == null) return;
    due = ApiDate.of(picked);
  }
  final goals = ref.read(apiProvider).goals;
  try {
    await goals.postGoalsByIdLifecycle(
      id: id,
      body: GoalLifecycleRequest(
        action: GoalLifecycleRequestAction.fromJson(action.value),
        target: target,
        due: due,
      ),
    );
    ref.read(goalsChangedProvider.notifier).changed();
    final retired = action == GoalProgressActionsItem.retire;
    messenger.showSnackBar(
      SnackBar(
        content: Text(retired ? l10n.goalRetired : l10n.goalAnswered),
        action: retired
            ? SnackBarAction(
                label: l10n.logUndo,
                onPressed: () => unawaited(() async {
                  await goals.postGoalsByIdLifecycle(
                    id: id,
                    body: const GoalLifecycleRequest(
                      action: GoalLifecycleRequestAction.reactivate,
                    ),
                  );
                  ref.read(goalsChangedProvider.notifier).changed();
                }()),
              )
            : null,
      ),
    );
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// Asks for a raised goal's new target and date.
Future<(num, String?)?> _askRaise(BuildContext context, GoalProgress goal) {
  final l10n = AppLocalizations.of(context);
  final unit = goal.unit ?? '';
  final value = TextEditingController();
  var due = DateTime.now().add(const Duration(days: 84));
  return showDialog<(num, String?)>(
    context: context,
    builder: (context) => StatefulBuilder(
      builder: (context, setDialog) => AlertDialog(
        title: Text(l10n.goalRaiseTitle),
        content: Column(
          mainAxisSize: MainAxisSize.min,
          children: [
            TextField(
              key: const ValueKey('raiseTargetField'),
              controller: value,
              autofocus: true,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
              ),
              decoration: InputDecoration(
                labelText: l10n.goalRaiseTarget(unit),
              ),
            ),
            if (goal.due != null)
              Row(
                children: [
                  Text(
                    l10n.goalRaiseDate,
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
                  ),
                  const Spacer(),
                  TextButton(
                    onPressed: () async {
                      final picked = await showDatePicker(
                        context: context,
                        initialDate: due,
                        firstDate: DateTime.now().add(const Duration(days: 1)),
                        lastDate: DateTime.now().add(const Duration(days: 800)),
                      );
                      if (picked != null) setDialog(() => due = picked);
                    },
                    child: Text(_day.format(due)),
                  ),
                ],
              ),
          ],
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context),
            child: Text(l10n.cancel),
          ),
          TextButton(
            key: const ValueKey('raiseDone'),
            onPressed: () {
              final v = num.tryParse(value.text.replaceAll(',', '.'));
              if (v == null) return;
              Navigator.pop(context, (
                v,
                goal.due == null ? null : ApiDate.of(due),
              ));
            },
            child: Text(l10n.milestoneEditDone),
          ),
        ],
      ),
    ),
  );
}
