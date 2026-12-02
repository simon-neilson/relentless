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
  });

  final List<GoalProgress> goals;

  /// The goal whose detail starts open, if any.
  final String? openGoal;

  /// The day shown, as the API writes it.
  final String date;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final good = goals.where((g) => _good(g.status)).length;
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
        Text(
          goalFigure(l10n, goal),
          style: TokenText.caption.copyWith(color: TokenColors.textMuted),
        ),
        const SizedBox(height: TokenSpace.s8),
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
                label:
                    '$name, ${goalStatusLabel(l10n, goal.status)}, '
                    '${goalFigure(l10n, goal)}',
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
    final unit = goal.unit ?? '';
    String amount(num? v) => '${goalAmount(v, unit)} $unit'.trim();
    final history = goal.history ?? const <GoalProgressHistoryItem>[];
    final rows = <(String, String)>[];

    // The goal in words, less its name, which the row already shows.
    if (goal.summary case final summary? when summary.isNotEmpty) {
      final prefix = '${goal.name}: ';
      final aim = summary.startsWith(prefix)
          ? summary.substring(prefix.length)
          : summary;
      rows.add((
        l10n.goalTarget,
        [aim, if (goal.due != null) l10n.goalDue(_date(goal.due))].join(' · '),
      ));
    }

    final ongoingLevel =
        goal.cadence == GoalProgressCadence.ongoing &&
        goal.kind == GoalProgressKind.measured &&
        (goal.start != null || goal.recentChange != null);
    if (goal.cadence == GoalProgressCadence.byDate) {
      rows.add((
        l10n.goalStarted,
        '${_date(goal.startedOn)} · ${amount(goal.start)}',
      ));
      if (goal.expected case final expected?) {
        var pace = amount(expected);
        if (goal.value case final value?) {
          final losing = (goal.target ?? 0) < (goal.start ?? 0);
          final gap = value - expected;
          final ahead = losing ? gap < 0 : gap > 0;
          final by = amount(gap.abs());
          if (gap != 0) {
            pace += ' · ${ahead ? l10n.goalAhead(by) : l10n.goalBehindBy(by)}';
          }
        }
        rows.add((l10n.goalPaceToday, pace));
      }
      if (goal.neededPerWeek case final needed?) {
        rows.add((
          l10n.goalNeeded,
          l10n.goalPerWeek('${StatsFormat.change(needed)} $unit'.trim()),
        ));
      }
    } else if (ongoingLevel) {
      if (goal.start != null) {
        rows.add((
          l10n.goalStarted,
          '${_date(goal.startedOn)} · ${amount(goal.start)}',
        ));
      }
      if (goal.recentChange case final change?) {
        rows.add((
          l10n.goalLastTwoWeeks,
          '${StatsFormat.change(change)} $unit'.trim(),
        ));
      }
    } else if (goal.cadence == GoalProgressCadence.weekly) {
      rows.add((
        l10n.goalPeriod,
        '${_date(goal.periodFrom)} – ${_date(goal.periodTo)}',
      ));
      if (goal.expected case final expected?
          when goal.kind != GoalProgressKind.habit) {
        rows.add((l10n.goalPace, amount(expected)));
      }
    }

    final done = history
        .where(
          (s) =>
              s == GoalProgressHistoryItem.done ||
              s == GoalProgressHistoryItem.onTrack,
        )
        .length;

    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        for (final (label, value) in rows)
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
        if (ongoingLevel && !_good(goal.status))
          Padding(
            padding: const EdgeInsets.only(bottom: TokenSpace.s4),
            child: Text(
              l10n.goalNoDateHint,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
        if (history.isNotEmpty)
          Padding(
            padding: const EdgeInsets.only(top: TokenSpace.s4),
            child: Semantics(
              label: l10n.goalHistoryA11y(done, history.length),
              excludeSemantics: true,
              child: Row(
                children: [
                  Text(
                    goal.cadence == GoalProgressCadence.daily
                        ? l10n.goalLastDays(history.length)
                        : l10n.goalLastWeeks(history.length),
                    style: TokenText.caption.copyWith(
                      color: TokenColors.textMuted,
                    ),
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
            ),
          ),
        Wrap(
          spacing: TokenSpace.s8,
          children: [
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
}
