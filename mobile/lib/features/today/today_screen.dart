import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/sync_pill.dart';
import '../log/entry_class.dart';
import '../log/log_queue.dart';
import '../../ui/energy_ring.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/macro_bar.dart';
import '../../ui/section_label.dart';
import '../../ui/stat_line.dart';
import '../../routing/app_routes.dart';
import '../health_connect/sync/health_connect_screen.dart';
import '../health_connect/sync/health_sync.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../health_connect/sync/sync_types.dart';
import '../shell/tab_page.dart';
import '../stats/show_working.dart';
import '../stats/balance_words.dart';
import '../stats/stats_format.dart';
import 'budget_card.dart';
import 'add_what_you_do_card.dart';
import 'getting_started_card.dart';
import 'today_more_cards.dart';
import 'goals_card.dart';
import 'goals_data.dart';
import 'holding_steady.dart';
import 'metric_tiles.dart';
import 'today_data.dart';

/// Today (FR-TRD-01, SPEC §7.4): the energy ring with energy in, active burn,
/// Estimated BMR and the balance; the calories left in the day's budget
/// against the target deficit (FR-TRD-07); macros against derived targets; the
/// metrics you choose (FR-TRD-09); and the timeline of entries. Swipe or use the
/// arrows to change day. Every calculated figure opens Show the working.
/// Tapping steps reads Health Connect again, and the day reloads whenever a
/// sync finishes.
class TodayScreen extends ConsumerWidget {
  const TodayScreen({super.key, this.openGoal});

  /// A goal whose detail starts open: a reminder tied to it was tapped
  /// (FR-NOT-03).
  final String? openGoal;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final day = ref.watch(shownDayProvider);
    final date = apiDate(day);
    final stats = ref.watch(dayStatsProvider(date));
    final entries = ref.watch(dayEntriesProvider(date));
    final today = ref.watch(currentDayProvider);
    final syncing = ref.watch(healthSyncProvider.select((s) => s.running));

    // A sync from anywhere (a tap on steps, opening the app) brings in new
    // device figures, so the day's stats are read again once it finishes.
    final layout = ref.watch(todayLayoutProvider).value;
    final cards = shownTodayCards(layout);
    final metrics = todayMetrics(layout);
    final tiles = (date: date, metrics: metrics.join(','));
    ref.listen(healthSyncProvider.select((s) => s.running), (was, now) {
      if (was == true && !now) {
        ref
          ..invalidate(dayStatsProvider(date))
          ..invalidate(dayTilesProvider(tiles));
      }
    });

    Future<void> refreshSteps() async {
      unawaited(HapticFeedback.selectionClick());
      final messenger = ScaffoldMessenger.of(context);
      void tell(String text, {bool setUp = false}) {
        messenger
          ..hideCurrentSnackBar()
          ..showSnackBar(
            SnackBar(
              content: Text(text),
              duration: const Duration(seconds: 6),
              action: SnackBarAction(
                label: setUp ? l10n.stepsSetUp : l10n.stepsSyncDetails,
                onPressed: () => context.push(AppRoutes.healthConnect),
              ),
            ),
          );
      }

      final sync = ref.read(healthSyncProvider);
      if (!sync.connected) {
        tell(l10n.stepsConnectHealthConnect, setUp: true);
        return;
      }
      if (sync.running) {
        tell(l10n.stepsSyncAlreadyRunning);
        return;
      }
      final run = await ref.read(healthSyncProvider.notifier).refreshToday();
      if (run == null) return;
      final steps = SyncType.steps.name;
      switch (run.outcome) {
        case SyncOutcome.unavailable:
          tell(l10n.syncRunUnavailable, setUp: true);
        case SyncOutcome.failed:
          tell(syncFailure(l10n, run));
        case SyncOutcome.done when run.typeErrors[steps] == 'not_permitted':
          tell(l10n.stepsNotPermitted, setUp: true);
        case SyncOutcome.done when run.typeErrors.containsKey(steps):
          tell(l10n.stepsReadFailed);
        case SyncOutcome.done when !run.readTypes.contains(steps):
          tell(l10n.stepsSwitchedOff, setUp: true);
        case SyncOutcome.done:
          break;
      }
    }

    // Today's standard cards in your order, and your goals (FR-GOAL-05,
    // FR-GOAL-06). Until they load, or if they can't, the default cards and
    // no goals card.
    final goals = ref.watch(goalsProvider(date)).value;

    Widget? goalsCard(List<String> shown) {
      if (goals == null) return null;
      final list = [
        for (final goal in goals.goals ?? const <GoalProgress>[])
          // A goal a shown standard card already covers isn't shown twice.
          if ((goal.showOnToday ?? true) &&
              !(goal.coveredBy != null && shown.contains(goal.coveredBy)))
            goal,
      ];
      // Every goal hidden or covered: nothing to add.
      if (list.isEmpty && (goals.goals?.isNotEmpty ?? false)) return null;
      return GoalsCard(goals: list, date: date, openGoal: openGoal);
    }

    void go(int days) {
      final next = day.add(Duration(days: days));
      if (next.isAfter(today)) return;
      ref.read(selectedDayProvider.notifier).show(next == today ? null : next);
    }

    return GestureDetector(
      behavior: HitTestBehavior.translucent,
      onHorizontalDragEnd: (details) {
        final velocity = details.primaryVelocity ?? 0;
        if (velocity > 300) go(-1);
        if (velocity < -300) go(1);
      },
      child: RefreshIndicator(
        onRefresh: () async {
          ref.invalidate(dayStatsProvider(date));
          ref.invalidate(dayEntriesProvider(date));
          ref.invalidate(goalsProvider(date));
          ref.invalidate(dayTilesProvider(tiles));
          await ref.read(dayStatsProvider(date).future);
        },
        child: TabPage(
          title: l10n.tabToday,
          header: _DayHeader(
            day: day,
            isToday: !day.isBefore(today),
            onPrevious: () => go(-1),
            onNext: day.isBefore(today) ? () => go(1) : null,
          ),
          children: switch (stats) {
            // While it reloads, the day it had stays up rather than a skeleton.
            AsyncData(:final value) || AsyncLoading(value: final value?) => [
              // Only for someone new, until they're set up.
              if (!day.isBefore(today) && ref.watch(gettingStartedProvider))
                const GettingStartedCard(),
              if (!day.isBefore(today) && ref.watch(showAddWhatYouDoProvider))
                const AddWhatYouDoCard(),
              ?goalsCard(cards),
              for (final key in cards)
                ...switch (key) {
                  'energy' => [
                    _EnergyCard(
                      day: value,
                      date: day,
                      hero: cards.firstOrNull == 'energy',
                      holding: isHoldingSteady(value, goals: goals?.goals),
                    ),
                    if (ref.watch(logQueueProvider).items.length
                        case final waiting when waiting > 0)
                      _WaitingToSync(count: waiting),
                  ],
                  'budget' => [
                    BudgetCard(
                      day: value,
                      partial: value.partial ?? false,
                      hero: cards.firstOrNull == 'budget',
                      holding: isHoldingSteady(value, goals: goals?.goals),
                    ),
                  ],
                  'macros' => [_MacrosCard(day: value)],
                  'metrics' when metrics.isNotEmpty => [
                    MetricsCard(
                      date: date,
                      metrics: metrics,
                      refreshingSteps: syncing,
                      onStepsTap: refreshSteps,
                    ),
                  ],
                  'timeline' => [_Timeline(entries: entries, date: date)],
                  // The coach and the next session are about today.
                  'coach' when !day.isBefore(today) => [const CoachLineCard()],
                  'session' when !day.isBefore(today) => [
                    const NextSessionCard(),
                  ],
                  _ => const <Widget>[],
                },
              Wrap(
                alignment: WrapAlignment.center,
                children: [
                  // The day's changes, each one undoable, straight from
                  // Today (FR-HIST-02; app review, recommendation 19).
                  TextButton.icon(
                    key: const ValueKey('todayHistory'),
                    onPressed: () =>
                        context.push(AppRoutes.logDayHistory(date)),
                    icon: const Icon(LucideIcons.history, size: 16),
                    label: Text(l10n.historyAndUndo),
                  ),
                  TextButton.icon(
                    key: const ValueKey('editToday'),
                    onPressed: () => context.push(AppRoutes.editToday),
                    icon: const Icon(LucideIcons.slidersHorizontal, size: 16),
                    label: Text(l10n.editToday),
                  ),
                ],
              ),
            ],
            AsyncError(:final error) => [
              GlassCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    ErrorMessage(ApiProblem.from(error).message(l10n)),
                    TextButton(
                      onPressed: () => ref.invalidate(dayStatsProvider(date)),
                      child: Text(l10n.tryAgain),
                    ),
                  ],
                ),
              ),
            ],
            _ => [const _Skeleton()],
          },
        ),
      ),
    );
  }
}

/// Logs kept on the phone aren't in the totals until the coach has read
/// them, so Today says how many are still to come (NFR-UX-06). Muted, not a
/// warning: they'll arrive by themselves.
class _WaitingToSync extends StatelessWidget {
  const _WaitingToSync({required this.count});

  final int count;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
      button: true,
      child: InkWell(
        borderRadius: BorderRadius.circular(TokenRadius.tile),
        onTap: () => showSyncSheet(context),
        child: Padding(
          padding: const EdgeInsets.symmetric(
            horizontal: TokenSpace.s4,
            vertical: TokenSpace.s4,
          ),
          child: Row(
            children: [
              const Icon(
                LucideIcons.cloudOff,
                size: 16,
                color: TokenColors.textMuted,
              ),
              const SizedBox(width: TokenSpace.s8),
              Expanded(
                child: Text(
                  l10n.todayWaitingToSync(count),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _DayHeader extends StatelessWidget {
  const _DayHeader({
    required this.day,
    required this.isToday,
    required this.onPrevious,
    required this.onNext,
  });

  final DateTime day;
  final bool isToday;
  final VoidCallback onPrevious;
  final VoidCallback? onNext;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Row(
      children: [
        Expanded(
          child: Semantics(
            header: true,
            container: true,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                SectionLabel(
                  isToday
                      ? l10n.todayLabel
                      : DateFormat('EEEE', 'en_AU').format(day),
                ),
                const SizedBox(height: 2),
                Text(
                  DateFormat('d MMMM', 'en_AU').format(day),
                  style: TokenText.displayL,
                ),
              ],
            ),
          ),
        ),
        _RoundButton(
          icon: LucideIcons.chevronLeft,
          label: l10n.previousDay,
          onTap: onPrevious,
        ),
        const SizedBox(width: TokenSpace.s8),
        _RoundButton(
          icon: LucideIcons.chevronRight,
          label: l10n.nextDay,
          onTap: onNext,
        ),
        const SizedBox(width: TokenSpace.s8),
      ],
    );
  }
}

class _RoundButton extends StatelessWidget {
  const _RoundButton({required this.icon, required this.label, this.onTap});

  final IconData icon;
  final String label;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    return Semantics(
      button: true,
      enabled: onTap != null,
      label: label,
      excludeSemantics: true,
      child: InkResponse(
        onTap: onTap,
        radius: TokenLayout.minTouchTarget / 2,
        child: Container(
          width: TokenLayout.minTouchTarget,
          height: TokenLayout.minTouchTarget,
          decoration: BoxDecoration(
            color: TokenColors.surfacePill,
            shape: BoxShape.circle,
            border: Border.all(
              color: TokenColors.borderGlass,
              width: TokenColors.borderGlassWidth,
            ),
          ),
          child: Icon(
            icon,
            size: 18,
            color: onTap == null
                ? TokenColors.textMuted.withValues(alpha: 0.4)
                : TokenColors.textPrimary,
          ),
        ),
      ),
    );
  }
}

/// The energy ring and its lines. On a day that's still open, Estimated BMR
/// builds up through the day ([bmrShareAt]), so the burn and the balance are
/// to the current minute rather than the whole day's.
class _EnergyCard extends ConsumerWidget {
  const _EnergyCard({
    required this.day,
    required this.date,
    required this.hero,
    required this.holding,
  });

  final DayResponse day;
  final DateTime date;

  /// The first card on Today.
  final bool hero;

  /// Holding steady (NFR-UX-12): the balance reads as over or under level,
  /// not as a deficit or a surplus.
  final bool holding;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final partial = day.partial ?? false;
    final bmr = day.estimatedBmr;
    final fullBmr = bmr?.value?.toDouble();
    var share = 1.0;
    if (partial) {
      ref.watch(minuteTickProvider);
      share = bmrShareAt(date, ref.watch(clockProvider)());
    }
    // The server's out and balance count the whole day's BMR; take off the
    // part of it not yet burnt.
    final notYet = fullBmr == null ? 0.0 : fullBmr * (1 - share);
    final intake = day.intake?.kcal;
    final out = day.out == null ? null : day.out! - notYet;
    final balance = day.balance == null ? null : day.balance! + notYet;
    final bmrSoFar = fullBmr == null ? null : fullBmr * share;
    final fraction = intake == null || out == null || out <= 0
        ? 0.0
        : (intake / out).toDouble();
    String? bmrNote;
    var bmrWarning = false;
    if (bmr?.lowConfidence ?? false) {
      bmrNote = l10n.bmrLowConfidence;
      bmrWarning = true;
    } else if (bmr?.leaningOnPrior ?? false) {
      bmrNote = l10n.bmrLeaningOnStart;
    }
    if (share < 1 && fullBmr != null) {
      final ofDay = l10n.bmrOfDay(StatsFormat.whole(fullBmr));
      bmrNote = bmrNote == null ? ofDay : '$ofDay · $bmrNote';
    }
    return GlassCard(
      hero: hero,
      child: Column(
        children: [
          Row(
            children: [
              EnergyRing(
                fraction: fraction,
                // No sign on the number: the caption says which way it
                // goes (app review, recommendation 2).
                value: StatsFormat.whole(balance?.abs()),
                caption: switch ((balance, partial)) {
                  (null, true) => l10n.balanceSoFar,
                  (null, false) => l10n.balanceCaption,
                  (final b?, true) when holding && b.round() == 0 =>
                    l10n.balanceLevelSoFar,
                  (final b?, true) when holding && b > 0 =>
                    l10n.balanceOverLevelSoFar,
                  (_, true) when holding => l10n.balanceUnderLevelSoFar,
                  (final b?, false) when holding && b.round() == 0 =>
                    l10n.balanceLevelCaption,
                  (final b?, false) when holding && b > 0 =>
                    l10n.balanceOverLevelCaption,
                  (_, false) when holding => l10n.balanceUnderLevelCaption,
                  (final b?, true) when b > 0 => l10n.balanceSurplusSoFar,
                  (_, true) => l10n.balanceDeficitSoFar,
                  (final b?, false) when b > 0 => l10n.balanceSurplusCaption,
                  (_, false) => l10n.balanceDeficitCaption,
                },
                semanticLabel: balance == null
                    ? l10n.balanceNone
                    : l10n.balanceSemantics(
                        StatsFormat.whole(balance.abs()),
                        switch (balance) {
                          _ when holding && balance.round() == 0 =>
                            l10n.holdLevel,
                          _ when holding && balance > 0 => l10n.holdOverLevel,
                          _ when holding => l10n.holdUnderLevel,
                          _ when balance <= 0 => l10n.deficit,
                          _ => l10n.surplus,
                        },
                      ),
                onTap: balance == null
                    ? null
                    : () => showWorking(
                        context,
                        workingFor('energy.balance', on: date),
                      ),
              ),
              const SizedBox(width: TokenSpace.s18),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    // Each figure opens what it's made of (FR-TRD-08).
                    StatLine(
                      label: l10n.eaten,
                      value: StatsFormat.whole(intake),
                      unit: l10n.kcal,
                      onTap: () => showWorking(
                        context,
                        workingFor('energy.intake', on: date),
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s10),
                    StatLine(
                      label: l10n.activeBurn,
                      value: StatsFormat.whole(day.activeKcal),
                      unit: l10n.kcal,
                      onTap: () => showWorking(
                        context,
                        workingFor('energy.active', on: date),
                      ),
                    ),
                    const SizedBox(height: TokenSpace.s10),
                    StatLine(
                      label: l10n.estimatedBmrShort,
                      value: StatsFormat.whole(bmrSoFar),
                      unit: l10n.kcal,
                      note: bmrNote,
                      warning: bmrWarning,
                      onTap: bmr?.value == null
                          ? null
                          : () => showWorking(
                              context,
                              workingFor('bmr.estimate', on: date),
                            ),
                    ),
                  ],
                ),
              ),
            ],
          ),
          // Active burn in its categories: with resting burn, the four a
          // day's burn is shared out between (§5.4).
          if (day.activeParts case final parts?) ...[
            const SizedBox(height: TokenSpace.s12),
            Row(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                for (final (label, kcal) in [
                  (l10n.burnSteps, parts.stepsKcal),
                  (l10n.burnWorkouts, parts.workoutsKcal),
                  (l10n.burnOther, parts.otherKcal),
                ])
                  Expanded(
                    child: StatLine(
                      label: label,
                      value: StatsFormat.whole(kcal),
                      unit: l10n.kcal,
                      onTap: () => showWorking(
                        context,
                        workingFor('energy.active', on: date),
                      ),
                    ),
                  ),
              ],
            ),
          ],
          if (day.balanceSmoothed != null) ...[
            const SizedBox(height: TokenSpace.s12),
            Semantics(
              button: true,
              child: InkWell(
                borderRadius: BorderRadius.circular(TokenRadius.chip),
                onTap: () => showWorking(
                  context,
                  workingFor('energy.balanceSmoothed', on: date),
                ),
                child: ConstrainedBox(
                  constraints: const BoxConstraints(
                    minHeight: TokenLayout.minTouchTarget,
                  ),
                  child: Row(
                    children: [
                      Expanded(
                        child: Text(
                          switch (day.balanceSmoothed) {
                            final b? when holding && b.round() == 0 =>
                              l10n.smoothedLevelLine,
                            final b when holding => l10n.smoothedDeficitLine(
                              levelInWords(l10n, b),
                            ),
                            final b => l10n.smoothedDeficitLine(
                              balanceInWords(l10n, b),
                            ),
                          },
                          style: TokenText.bodyS.copyWith(
                            color: TokenColors.textMuted,
                          ),
                        ),
                      ),
                      const Icon(
                        LucideIcons.chevronRight,
                        size: 16,
                        color: TokenColors.textMuted,
                      ),
                    ],
                  ),
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}

class _MacrosCard extends StatefulWidget {
  const _MacrosCard({required this.day});

  final DayResponse day;

  @override
  State<_MacrosCard> createState() => _MacrosCardState();
}

class _MacrosCardState extends State<_MacrosCard> {
  /// Whether the protein breakdown (so far, target, to go) is open.
  bool _open = false;

  num? _target(String metric) {
    for (final target in widget.day.targets ?? const <TargetView>[]) {
      if (target.metric == metric) return target.value;
    }
    return null;
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final intake = widget.day.intake;
    final protein = intake?.proteinG;
    final proteinTarget = _target('intake.protein');
    final amount = StatsFormat.whole(protein ?? 0);
    final summary = Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          crossAxisAlignment: CrossAxisAlignment.baseline,
          textBaseline: TextBaseline.alphabetic,
          children: [
            Text(l10n.protein, style: TokenText.bodyS),
            const SizedBox(width: TokenSpace.s4),
            AnimatedRotation(
              turns: _open ? 0.5 : 0,
              duration: MediaQuery.of(context).disableAnimations
                  ? Duration.zero
                  : TokenMotion.fast,
              child: const Icon(
                LucideIcons.chevronDown,
                size: 16,
                color: TokenColors.textMuted,
              ),
            ),
            const Spacer(),
            Text.rich(
              TextSpan(
                text: '${StatsFormat.whole(protein)} g',
                style: TokenText.displayM.copyWith(fontSize: 18),
                children: [
                  if (proteinTarget != null)
                    TextSpan(
                      text:
                          ' ${l10n.ofTarget(StatsFormat.whole(proteinTarget))}',
                      style: TokenText.bodyS.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                ],
              ),
            ),
          ],
        ),
        const SizedBox(height: TokenSpace.s10),
        MacroBar(
          value: (protein ?? 0).toDouble(),
          target: proteinTarget?.toDouble(),
        ),
      ],
    );
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Semantics(
            container: true,
            button: true,
            expanded: _open,
            label: proteinTarget == null
                ? l10n.macroBarSemantics(l10n.protein, amount)
                : l10n.macroBarSemanticsTarget(
                    l10n.protein,
                    amount,
                    StatsFormat.whole(proteinTarget),
                  ),
            child: InkWell(
              key: const ValueKey('proteinBar'),
              onTap: () => setState(() => _open = !_open),
              borderRadius: BorderRadius.circular(TokenRadius.chip),
              child: ConstrainedBox(
                constraints: const BoxConstraints(
                  minHeight: TokenLayout.minTouchTarget,
                ),
                child: Padding(
                  padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
                  child: ExcludeSemantics(child: summary),
                ),
              ),
            ),
          ),
          AnimatedSize(
            duration: MediaQuery.of(context).disableAnimations
                ? Duration.zero
                : TokenMotion.base,
            curve: TokenMotion.ease,
            alignment: Alignment.topCenter,
            child: _open
                ? Padding(
                    padding: const EdgeInsets.only(top: TokenSpace.s10),
                    child: _MacroBreakdown(
                      value: protein ?? 0,
                      target: proteinTarget,
                    ),
                  )
                : const SizedBox(width: double.infinity),
          ),
          const SizedBox(height: TokenSpace.s12),
          Row(
            children: [
              for (final (label, value, metric) in [
                (l10n.carbs, intake?.carbsG, 'intake.carbs'),
                (l10n.fat, intake?.fatG, 'intake.fat'),
                (l10n.fibre, intake?.fibreG, 'intake.fibre'),
              ]) ...[
                Expanded(
                  child: _MacroChip(
                    label: label,
                    value: value,
                    target: _target(metric),
                  ),
                ),
                if (metric != 'intake.fibre')
                  const SizedBox(width: TokenSpace.s8),
              ],
            ],
          ),
        ],
      ),
    );
  }
}

/// A macro's figures in words, opened by tapping its bar: so far, the day's
/// target, and what's left (or how far over), with the share of the target.
class _MacroBreakdown extends StatelessWidget {
  const _MacroBreakdown({required this.value, this.target});

  final num value;
  final num? target;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final left = target == null ? null : target! - value;
    final over = left != null && left < 0;
    Widget figure(String label, String text, {Key? key}) => Expanded(
      child: Column(
        key: key,
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: 2),
          Text(text, style: TokenText.displayM.copyWith(fontSize: 16)),
        ],
      ),
    );
    return Container(
      width: double.infinity,
      padding: const EdgeInsets.all(TokenSpace.s12),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        border: Border.all(color: TokenColors.borderGlass),
        borderRadius: BorderRadius.circular(TokenRadius.chip),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              figure(l10n.macroSoFar, '${StatsFormat.whole(value)} g'),
              figure(
                l10n.macroTarget,
                target == null
                    ? l10n.macroNoTarget
                    : '${StatsFormat.whole(target)} g',
              ),
              if (left != null)
                figure(
                  over ? l10n.macroOver : l10n.macroToGo,
                  '${StatsFormat.whole(left.abs())} g',
                ),
            ],
          ),
          if (target != null && target! > 0) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              l10n.macroPercentOfTarget(
                StatsFormat.whole(value / target! * 100),
              ),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}

class _MacroChip extends StatelessWidget {
  const _MacroChip({required this.label, this.value, this.target});

  final String label;
  final num? value;
  final num? target;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s10,
        vertical: TokenSpace.s8,
      ),
      decoration: BoxDecoration(
        color: TokenColors.surfacePill,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
          Text(
            '${StatsFormat.whole(value)} g',
            style: TokenText.displayM.copyWith(fontSize: 16),
          ),
          if (target != null)
            Text(
              l10n.ofTarget(StatsFormat.whole(target)),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
        ],
      ),
    );
  }
}

class _Timeline extends StatelessWidget {
  const _Timeline({required this.entries, required this.date});

  final AsyncValue<DayView> entries;

  /// The day, as the API writes it.
  final String date;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final list = switch (entries) {
      AsyncData(:final value) => value.entries ?? const <Entry>[],
      _ => const <Entry>[],
    };
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(child: SectionLabel(l10n.timeline)),
              TextButton.icon(
                onPressed: () => context.push(AppRoutes.logDayHistory(date)),
                icon: const Icon(LucideIcons.history, size: 16),
                label: Text(l10n.historyAndUndo),
              ),
            ],
          ),
          if (entries is AsyncError)
            Text(
              l10n.timelineUnavailable,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            )
          else if (list.isEmpty)
            Text(
              l10n.timelineEmpty,
              style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
            )
          else
            for (final entry in list) _EntryRow(entry: entry),
        ],
      ),
    );
  }
}

class _EntryRow extends StatelessWidget {
  const _EntryRow({required this.entry});

  final Entry entry;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final amount = switch (entry.kind) {
      EntryKind.food => '${StatsFormat.whole(entry.food?.kcal)} ${l10n.kcal}',
      // A session that burned nothing shows its minutes (FR-TRN-41).
      EntryKind.activity =>
        entry.activity?.activeKcal != null
            ? '−${StatsFormat.whole(entry.activity!.activeKcal)} ${l10n.kcal}'
            : entry.activity?.steps != null
            ? '${StatsFormat.whole(entry.activity!.steps)} ${l10n.stepsUnit}'
            : entry.activity?.durationMin != null
            ? l10n.logMinutes(StatsFormat.whole(entry.activity!.durationMin))
            : '',
      EntryKind.measurement =>
        '${StatsFormat.oneDp(entry.measurement?.value)} ${entry.measurement?.unit ?? ''}',
      _ => '',
    };
    final provenance = switch (entry.provenance) {
      EntryProvenance.estimated => l10n.provenanceEstimated,
      EntryProvenance.reconstructed => l10n.provenanceReconstructed,
      _ => null,
    };
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: TokenSpace.s8),
      child: Row(
        children: [
          SizedBox(
            width: 48,
            child: Text(
              entry.time == null ? '' : entry.time!.substring(0, 5),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ),
          EntryKindChip(entry: entry, size: 28),
          const SizedBox(width: TokenSpace.s10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(entry.description ?? '', style: TokenText.bodyS),
                if (provenance != null)
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: Container(
                      padding: const EdgeInsets.symmetric(
                        horizontal: 6,
                        vertical: 1,
                      ),
                      decoration: BoxDecoration(
                        borderRadius: BorderRadius.circular(TokenRadius.pill),
                        border: Border.all(color: TokenColors.borderGlass),
                      ),
                      child: Text(
                        provenance,
                        style: TokenText.caption.copyWith(
                          color: TokenColors.accentLight,
                          fontSize: 11,
                        ),
                      ),
                    ),
                  ),
              ],
            ),
          ),
          Text(
            amount,
            style: TokenText.bodyS.copyWith(
              color: entryClassOf(entry) == EntryClass.estimated
                  ? TokenColors.textMuted
                  : null,
            ),
          ),
        ],
      ),
    );
  }
}

/// Shown while the day loads (NFR-UX-04): the cards' shapes, without numbers.
class _Skeleton extends StatelessWidget {
  const _Skeleton();

  @override
  Widget build(BuildContext context) {
    Widget block(double height) => Container(
      height: height,
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(TokenRadius.card),
      ),
    );
    return Column(
      children: [
        block(186),
        const SizedBox(height: TokenLayout.cardGap),
        block(132),
      ],
    );
  }
}
