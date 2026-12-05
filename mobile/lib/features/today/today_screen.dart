import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../auth/demo_account.dart';
import '../goals/goal_page_data.dart';
import '../goals/to_check.dart';
import '../shell/goals_layout.dart';
import '../../api/api_problem.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/sync_pill.dart';
import '../log/log_queue.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/motion.dart';
import '../../ui/section_label.dart';
import '../../routing/app_routes.dart';
import '../health_connect/sync/health_connect_screen.dart';
import '../health_connect/sync/health_sync.dart';
import '../health_connect/sync/health_sync_controller.dart';
import '../health_connect/sync/sync_types.dart';
import '../recap/recap_data.dart';
import '../recap/recap_today_card.dart';
import '../shell/tab_page.dart';
import 'budget_card.dart';
import 'add_what_you_do_card.dart';
import 'coming_up_card.dart';
import '../settings/calendar/calendar_feeds.dart';
import 'getting_started_card.dart';
import 'today_more_cards.dart';
import 'goals_card.dart';
import 'milestone_moment.dart';
import 'goals_data.dart';
import 'holding_steady.dart';
import 'metric_tiles.dart';
import 'today_data.dart';
import 'today_energy_card.dart';
import 'today_macros_card.dart';
import 'today_timeline.dart';
import '../health_connect/device_hub.dart';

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
    // Your week takes its place only while it shows, so the hero card stays
    // the first one on screen (FR-COACH-11).
    final recapShows = ref.watch(recapOnTodayProvider);
    final cards = [
      for (final key in shownTodayCards(layout))
        if (key != recapTodayCard || recapShows) key,
    ];
    final metrics = todayMetrics(layout);
    final tiles = (date: date, metrics: metrics.join(','));
    ref.listen(healthSyncProvider.select((s) => s.running), (was, now) {
      if (was == true && !now) {
        ref
          ..invalidate(dayStatsProvider(date))
          ..invalidate(dayTilesProvider(tiles));
      }
    });

    // Today's standard cards in your order, and your goals (FR-GOAL-05,
    // FR-GOAL-06). Until they load, or if they can't, the default cards and
    // no goals card.
    final goals = ref.watch(goalsProvider(date)).value;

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
          ref.invalidate(comingUpProvider);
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
            AsyncData(:final value) ||
            AsyncLoading(value: final value?) => _cards(
              context,
              ref,
              value,
              day: day,
              isPast: day.isBefore(today),
              cards: cards,
              metrics: metrics,
              entries: entries,
              goals: goals,
              syncing: syncing,
            ),
            AsyncError(:final error) => [_DayError(error: error, date: date)],
            _ => [const _Skeleton()],
          },
        ),
      ),
    );
  }

  /// What's waiting on an answer (FR-TRD-16): under Your goals, in the
  /// standard layout too once something is waiting. A change to a goal comes
  /// first, above them, since the goals shown wait on it (D78).
  ({Widget? card, bool first}) _toCheck(
    WidgetRef ref,
    String date,
    bool isPast,
    bool goalsLayout,
  ) {
    if (isPast) return (card: null, first: false);
    final checks =
        ref.watch(todayChecksProvider(date)).value?.items ??
        const <TodayCheck>[];
    final shown = goalsLayout || checks.isNotEmpty;
    return (
      card: shown ? ToCheckCard(date: date) : null,
      first: checks.any((c) => c.kind == TodayCheckKind.goalToConfirm),
    );
  }

  /// The day's cards in your order, with your goals first and the history and
  /// edit buttons last.
  List<Widget> _cards(
    BuildContext context,
    WidgetRef ref,
    DayResponse value, {
    required DateTime day,
    required bool isPast,
    required List<String> cards,
    required List<String> metrics,
    required AsyncValue<DayView> entries,
    required GoalsResponse? goals,
    required bool syncing,
  }) {
    final date = apiDate(day);
    final holding = isHoldingSteady(value, goals: goals?.goals);
    final goalsLayout = ref.watch(goalsLayoutProvider);
    final goalsCard = _goalsCard(
      goals,
      cards,
      date,
      isToday: !isPast,
      changedFirst: goalsLayout,
    );
    // One hero a screen (DESIGN.md §2): with the goal hero up, the first
    // standard card is a plain one.
    final heroFree = goalsCard is! GoalsCard || goalsCard.goals.isEmpty;
    final checks = _toCheck(ref, date, isPast, goalsLayout);
    return [
      if (!isPast) ..._leadCards(ref, goals, day),
      if (checks.first) ?checks.card,
      ?goalsCard,
      if (!checks.first) ?checks.card,
      if (!isPast) ..._comingUpCards(ref),
      for (final key in cards)
        ..._standardCard(
          context,
          ref,
          key,
          value: value,
          day: day,
          isPast: isPast,
          heroFree: heroFree && cards.firstOrNull == key,
          holding: holding,
          metrics: metrics,
          entries: entries,
          syncing: syncing,
          goalsLayout: goalsLayout,
        ),
      _DayActions(date: date),
    ];
  }

  /// Today's cards above your goals.
  List<Widget> _leadCards(WidgetRef ref, GoalsResponse? goals, DateTime day) =>
      [
        // Only for someone new, until they're set up.
        if (ref.watch(gettingStartedProvider)) const GettingStartedCard(),
        if (ref.watch(showAddWhatYouDoProvider)) const AddWhatYouDoCard(),
        // A milestone reached plays its moment once, above the goals.
        if (goals?.goals case final all? when all.isNotEmpty)
          MilestoneMomentCard(goals: all, day: day),
      ];

  /// What's coming up, under your goals.
  List<Widget> _comingUpCards(WidgetRef ref) => [
    // Dates from your calendars, never sessions (FR-SRC-08). Only there
    // when something is coming up, so it adds no gap otherwise.
    if (ref.watch(comingUpProvider).value?.items?.isNotEmpty ?? false)
      const ComingUpCard(),
  ];

  /// One of the standard cards, by its key; [heroFree] when it's the first
  /// and no goal hero is up.
  List<Widget> _standardCard(
    BuildContext context,
    WidgetRef ref,
    String key, {
    required DayResponse value,
    required DateTime day,
    required bool isPast,
    required bool heroFree,
    required bool holding,
    required List<String> metrics,
    required AsyncValue<DayView> entries,
    required bool syncing,
    required bool goalsLayout,
  }) {
    final date = apiDate(day);
    return switch (key) {
      'energy' => [
        EnergyCard(day: value, date: day, hero: heroFree, holding: holding),
        if (ref.watch(logQueueProvider).items.length case final waiting
            when waiting > 0)
          _WaitingToSync(count: waiting),
      ],
      'budget' => [
        BudgetCard(
          day: value,
          partial: value.partial ?? false,
          hero: heroFree,
          holding: holding,
        ),
      ],
      'macros' => [MacrosCard(day: value)],
      'metrics' when metrics.isNotEmpty => [
        MetricsCard(
          date: date,
          metrics: metrics,
          refreshingSteps: syncing,
          onStepsTap: () => _refreshSteps(context, ref),
          showNormal: goalsLayout,
        ),
      ],
      'timeline' => [TodayTimeline(entries: entries, date: date)],
      // Last week's story, for the first days of a week (FR-COACH-11).
      'recap' when !isPast => [const RecapTodayCard()],
      // The coach and the next session are about today.
      'coach' when !isPast => [const CoachLineCard()],
      'session' when !isPast => [const NextSessionCard()],
      _ => const <Widget>[],
    };
  }

  /// Your goals, less any hidden from Today or already covered by a standard
  /// card shown; null until they load, or when every goal is left out.
  Widget? _goalsCard(
    GoalsResponse? goals,
    List<String> shown,
    String date, {
    required bool isToday,
    bool changedFirst = false,
  }) {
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
    return GoalsCard(
      goals: list,
      date: date,
      openGoal: openGoal,
      line: goals.line,
      isToday: isToday,
      changedFirst: changedFirst,
      // The day's first look at its goals plays the entrance, once.
      reveal: list.isNotEmpty && Entrances.firstTime('today-goals-$date'),
    );
  }
}

/// Tapping steps reads Health Connect again, and says why when it can't.
Future<void> _refreshSteps(BuildContext context, WidgetRef ref) async {
  // A demo account's steps come from its made-up sources, not this phone
  // (FR-ACC-12).
  if (ref.read(demoAccountProvider)) return;
  final l10n = AppLocalizations.of(context);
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

  // A phone without a health hub (an iPhone, for now) has nothing to read.
  if (ref.read(deviceHubProvider) == null) return;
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

/// The day's changes, each one undoable, straight from Today (FR-HIST-02;
/// app review, recommendation 19), and editing what Today shows.
class _DayActions extends StatelessWidget {
  const _DayActions({required this.date});

  final String date;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Wrap(
      alignment: WrapAlignment.center,
      children: [
        TextButton.icon(
          key: const ValueKey('todayHistory'),
          onPressed: () => context.push(AppRoutes.logDayHistory(date)),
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
    );
  }
}

/// The day's stats couldn't load: why, and a way to try again.
class _DayError extends ConsumerWidget {
  const _DayError({required this.error, required this.date});

  final Object error;
  final String date;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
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
