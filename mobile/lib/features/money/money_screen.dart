import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/bottom_insets.dart';
import '../../ui/error_message.dart';
import '../../ui/glass_card.dart';
import '../../ui/goal_bar.dart';
import '../../ui/gradient_button.dart';
import '../../ui/screen_background.dart';
import '../../ui/section_label.dart';
import '../log/log_date.dart';
import '../today/goals_card.dart';
import '../today/goals_data.dart';
import 'money_budget_sheet.dart';
import 'money_check_in.dart';
import 'money_data.dart';
import 'money_feeds.dart';
import 'money_record_sheet.dart';

final _day = DateFormat('d MMM');

/// The Money screen (FR-MON-12): this money month, your money goals, what's
/// to review, spending against your usual, your accounts and your records.
/// Nothing is guessed: a month is judged only to the last day every account
/// is loaded for, and says which isn't (FR-MON-09).
class MoneyScreen extends ConsumerWidget {
  const MoneyScreen({super.key});

  Future<void> _add(BuildContext context, WidgetRef ref) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final summary = ref.read(moneySummaryProvider).value;
    final request = await showAppSheet<MoneyTransactionRequest>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => MoneyRecordSheet(
        accounts: [
          for (final a in summary?.accounts ?? const <MoneyAccountView>[])
            if (a.archived != true) a,
        ],
      ),
    );
    if (request == null || !context.mounted) return;
    try {
      await ref.read(apiProvider).money.postMoneyTransactions(body: request);
      ref
        ..invalidate(moneySummaryProvider)
        ..invalidate(moneyRecordsProvider)
        ..read(goalsChangedProvider.notifier).changed();
      messenger.showSnackBar(SnackBar(content: Text(l10n.moneyRecordAdded)));
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
  }

  /// Makes the budget, or changes the one this month is judged by.
  Future<void> _budget(
    BuildContext context,
    WidgetRef ref,
    GoalProgress? goal,
    String today,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final budgets = await ref.read(moneyBudgetsProvider.future);
    if (!context.mounted) return;
    final budget = goal == null
        ? null
        : budgets.where((b) => b.metric == goal.metric).firstOrNull;
    final outcome = await showAppSheet<MoneyBudgetOutcome>(
      context: context,
      isScrollControlled: true,
      useSafeArea: true,
      builder: (_) => MoneyBudgetSheet(budget: budget),
    );
    if (outcome == null) return;
    ref
      ..invalidate(moneyBudgetsProvider)
      ..invalidate(goalsProvider(today))
      ..read(goalsChangedProvider.notifier).changed();
    messenger.showSnackBar(
      SnackBar(
        content: Text(
          outcome == MoneyBudgetOutcome.saved
              ? l10n.moneyBudgetSaved
              : l10n.moneyBudgetRemoved,
        ),
      ),
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final summary = ref.watch(moneySummaryProvider);
    // Opening Money fetches any bank feed that's due (FR-MON-17).
    ref.watch(bankFeedsProvider);
    final today = isoDate(todayBy(ref.watch(clockProvider)));
    final goals = moneyGoalsOf(ref, today);
    final budget = moneyBudgetOf(goals);
    return ScreenBackground(
      child: Scaffold(
        backgroundColor: Colors.transparent,
        appBar: AppBar(
          leading: IconButton(
            icon: const Icon(LucideIcons.chevronLeft),
            tooltip: MaterialLocalizations.of(context).backButtonTooltip,
            onPressed: context.pop,
          ),
          title: Text(l10n.moneyTitle),
        ),
        body: RefreshIndicator(
          onRefresh: () async {
            await refreshBankFeeds(ref);
            ref
              ..invalidate(moneySummaryProvider)
              ..invalidate(moneyRecordsProvider)
              ..invalidate(goalsProvider(today));
            await ref.read(moneySummaryProvider.future);
          },
          child: switch (summary) {
            AsyncData(:final value) => _Body(
              summary: value,
              goals: goals,
              budget: budget,
              onBudget: () => _budget(context, ref, budget, today),
            ),
            AsyncError(:final error) => ListView(
              padding: const EdgeInsets.all(TokenLayout.screenPaddingX),
              children: [ErrorMessage(ApiProblem.from(error).message(l10n))],
            ),
            _ => const Center(child: CircularProgressIndicator()),
          },
        ),
        bottomNavigationBar: BottomActionBar(
          child: GradientButton(
            label: l10n.moneyAddRecord,
            onPressed: summary.hasValue ? () => _add(context, ref) : null,
          ),
        ),
      ),
    );
  }
}

/// Today's money goals, from Goals.
List<GoalProgress> moneyGoalsOf(WidgetRef ref, String today) => [
  for (final g
      in ref.watch(goalsProvider(today)).value?.goals ?? const <GoalProgress>[])
    if (g.metric?.startsWith('money.') ?? false) g,
];

/// The budget this money month is judged by, if there is one.
GoalProgress? moneyBudgetOf(List<GoalProgress> goals) => goals
    .where(
      (g) =>
          (g.metric?.startsWith('money.budget.') ?? false) &&
          g.cadence == GoalProgressCadence.monthly,
    )
    .firstOrNull;

/// The Money screen in short, on the page of a session category whose panel
/// is money (FR-MON-13): this money month, what's to review, and the way into
/// the whole screen. Nothing until the month loads.
class MoneyPanel extends ConsumerWidget {
  const MoneyPanel({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final summary = ref.watch(moneySummaryProvider).value;
    if (summary == null) return const SizedBox.shrink();
    final today = isoDate(todayBy(ref.watch(clockProvider)));
    final toReview = summary.toReview ?? 0;
    void open() => context.push(AppRoutes.money);
    return Column(
      key: const ValueKey('moneyPanel'),
      children: [
        _Month(
          summary: summary,
          budget: moneyBudgetOf(moneyGoalsOf(ref, today)),
          onBudget: open,
        ),
        const SizedBox(height: TokenLayout.cardGap),
        GlassCard(
          padding: EdgeInsets.zero,
          child: ListTile(
            minTileHeight: 56,
            leading: const Icon(LucideIcons.wallet),
            title: Text(l10n.moneyOpen),
            subtitle: toReview > 0 ? Text(l10n.moneyToReview(toReview)) : null,
            trailing: const Icon(LucideIcons.chevronRight),
            onTap: open,
          ),
        ),
      ],
    );
  }
}

class _Body extends ConsumerWidget {
  const _Body({
    required this.summary,
    required this.goals,
    required this.onBudget,
    this.budget,
  });

  final MoneySummaryResponse summary;
  final List<GoalProgress> goals;
  final GoalProgress? budget;
  final VoidCallback onBudget;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final records = ref.watch(moneyRecordsProvider).value;
    final categories = {
      for (final c
          in ref.watch(moneyCategoriesProvider).value ??
              const <MoneyCategoryView>[])
        c.id: c.name ?? '',
    };
    const gap = SizedBox(height: TokenLayout.cardGap);
    return ListView(
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        TokenSpace.s24,
      ),
      children: [
        _Month(summary: summary, budget: budget, onBudget: onBudget),
        if (goals.isNotEmpty) ...[
          gap,
          SectionLabel(l10n.moneyGoals),
          const SizedBox(height: TokenSpace.s8),
          _Goals(goals: goals),
        ],
        if ((summary.toReview ?? 0) > 0) ...[
          gap,
          GlassCard(
            child: Row(
              children: [
                const Icon(LucideIcons.listChecks),
                const SizedBox(width: TokenSpace.s12),
                Expanded(
                  child: Text(l10n.moneyToReview(summary.toReview ?? 0)),
                ),
                if (moneyCheckInStarter(ref) case final type?)
                  TextButton(
                    onPressed: () => startMoneyCheckIn(context, ref, type),
                    child: Text(l10n.moneyCheckInStart),
                  ),
              ],
            ),
          ),
        ],
        if ((summary.byCategory ?? const []).isNotEmpty) ...[
          gap,
          SectionLabel(l10n.moneyByCategory),
          const SizedBox(height: TokenSpace.s8),
          _ByCategory(summary: summary),
        ],
        gap,
        SectionLabel(l10n.moneyAccounts),
        const SizedBox(height: TokenSpace.s8),
        _Accounts(accounts: summary.accounts ?? const []),
        const SizedBox(height: TokenSpace.s8),
        const MoneyFeedsCard(),
        gap,
        SectionLabel(l10n.moneyRecords(moneyRecordDays)),
        const SizedBox(height: TokenSpace.s8),
        _Records(records: records, categories: categories),
      ],
    );
  }
}

/// This money month: spent, money in and the days left, against the budget
/// when there is one, with the pace for the day it's judged to.
class _Month extends ConsumerWidget {
  const _Month({required this.summary, required this.onBudget, this.budget});

  final MoneySummaryResponse summary;
  final GoalProgress? budget;
  final VoidCallback onBudget;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final from = DateTime.tryParse(summary.from ?? '');
    final to = DateTime.tryParse(summary.to ?? '');
    final now = DateUtils.dateOnly(ref.watch(clockProvider)());
    final daysLeft = to == null ? null : to.difference(now).inDays + 1;
    final budget = this.budget;
    final target = budget?.target?.toDouble();
    final missing = summary.missing ?? const <String>[];
    final judged = DateTime.tryParse(summary.judgedTo ?? '');
    final note = switch ((judged, missing.isEmpty)) {
      (null, _) => l10n.moneyNothingLoaded,
      (final d?, false) => l10n.moneyJudgedToMissing(
        _day.format(d),
        missing.join(', '),
      ),
      _ => null,
    };
    return GlassCard(
      hero: true,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            from == null || to == null
                ? l10n.moneyMonth
                : l10n.moneyMonthDates(_day.format(from), _day.format(to)),
            style: TokenText.label.copyWith(color: TokenColors.textMuted),
          ),
          const SizedBox(height: TokenSpace.s4),
          Text(moneyWhole(summary.spentCents), style: TokenText.displayL),
          Text(
            [
              if (target != null)
                l10n.moneySpentOf(moneyWhole(target * 100))
              else
                l10n.moneySpent,
              l10n.moneyIn(moneyWhole(summary.inCents)),
              if (daysLeft != null && daysLeft > 0)
                l10n.moneyDaysLeft(daysLeft),
            ].join(' · '),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          if (budget != null && target != null && target > 0) ...[
            const SizedBox(height: TokenSpace.s12),
            GoalBar(
              progress: (budget.value ?? 0) / target,
              colour: goalStatusColour(budget.status, budget.severity),
              pace: budget.expected == null
                  ? null
                  : (budget.expected! / target).clamp(0, 1).toDouble(),
            ),
          ],
          if (note != null) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              note,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
          const SizedBox(height: TokenSpace.s4),
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton.icon(
              key: const ValueKey('moneyBudget'),
              onPressed: onBudget,
              icon: Icon(
                budget == null ? LucideIcons.plus : LucideIcons.pencil,
              ),
              label: Text(
                budget == null ? l10n.moneyBudgetSet : l10n.moneyBudgetChange,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

/// Your money goals, as on the Goals tab: each with its figure and status.
class _Goals extends StatelessWidget {
  const _Goals({required this.goals});

  final List<GoalProgress> goals;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        children: [
          for (final (i, g) in goals.indexed) ...[
            if (i > 0) const SizedBox(height: TokenSpace.s12),
            Row(
              children: [
                Expanded(child: Text(g.name ?? '')),
                Text(
                  '${moneyWhole(g.value == null ? null : g.value! * 100)}'
                  ' / ${moneyWhole((g.target ?? 0) * 100)}',
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
                const SizedBox(width: TokenSpace.s12),
                Text(
                  goalStatusLabel(l10n, g.status),
                  style: TokenText.bodyS.copyWith(
                    color: goalStatusColour(g.status, g.severity),
                    fontWeight: FontWeight.w600,
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }
}

/// Each category this month against its usual month (the median of the last
/// six covered months). Orange is ahead of the month's pace.
class _ByCategory extends ConsumerWidget {
  const _ByCategory({required this.summary});

  final MoneySummaryResponse summary;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final from = DateTime.tryParse(summary.from ?? '');
    final to = DateTime.tryParse(summary.to ?? '');
    final now = DateUtils.dateOnly(ref.watch(clockProvider)());
    final gone = from == null || to == null
        ? 1.0
        : ((now.difference(from).inDays + 1) / (to.difference(from).inDays + 1))
              .clamp(0.0, 1.0);
    final figures = summary.byCategory ?? const <MoneyCategoryFigure>[];
    final hasUsual = figures.any((f) => f.usualCents != null);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final f in figures) ...[
            Padding(
              padding: const EdgeInsets.symmetric(vertical: TokenSpace.s4),
              child: Row(
                children: [
                  SizedBox(
                    width: 104,
                    child: Text(
                      f.name ?? '',
                      overflow: TextOverflow.ellipsis,
                      style: TokenText.bodyS,
                    ),
                  ),
                  const SizedBox(width: TokenSpace.s8),
                  Expanded(child: _bar(f, gone)),
                  const SizedBox(width: TokenSpace.s8),
                  SizedBox(
                    width: 64,
                    child: Text(
                      moneyWhole(f.spentCents),
                      textAlign: TextAlign.right,
                      style: TokenText.bodyS,
                    ),
                  ),
                ],
              ),
            ),
          ],
          const SizedBox(height: TokenSpace.s8),
          Text(
            hasUsual ? l10n.moneyByCategoryNote : l10n.moneyByCategoryNoUsual,
            style: TokenText.caption.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
    );
  }

  Widget _bar(MoneyCategoryFigure f, double gone) {
    final spent = (f.spentCents ?? 0).toDouble();
    final usual = f.usualCents?.toDouble();
    final biggest = (summary.byCategory ?? const <MoneyCategoryFigure>[])
        .map((c) => (c.spentCents ?? 0).toDouble())
        .fold(1.0, (a, b) => a > b ? a : b);
    final scale = usual != null && usual > 0
        ? (usual > spent ? usual : spent)
        : biggest;
    final ahead = usual != null && usual > 0 && spent > usual * gone;
    return Semantics(
      label: f.usualCents == null ? null : moneyWhole(f.usualCents),
      child: ClipRRect(
        borderRadius: BorderRadius.circular(3),
        child: LinearProgressIndicator(
          value: scale <= 0 ? 0 : (spent / scale).clamp(0, 1),
          minHeight: 6,
          backgroundColor: TokenColors.surfaceTrack,
          color: ahead ? TokenColors.statusBehind : TokenColors.accentLight,
        ),
      ),
    );
  }
}

/// Each account with its balance and the last day it's loaded for.
class _Accounts extends StatelessWidget {
  const _Accounts({required this.accounts});

  final List<MoneyAccountView> accounts;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final live = [
      for (final a in accounts)
        if (a.archived != true) a,
    ];
    if (live.isEmpty) {
      return GlassCard(
        child: Text(
          l10n.moneyNoAccounts,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      );
    }
    return GlassCard(
      child: Column(
        children: [
          for (final (i, a) in live.indexed) ...[
            if (i > 0) const SizedBox(height: TokenSpace.s12),
            Row(
              children: [
                Expanded(
                  child: Text(
                    [
                      a.name ?? '',
                      if (a.last4 != null) '··${a.last4}',
                    ].join(' '),
                  ),
                ),
                Text(
                  _state(l10n, a),
                  style: TokenText.bodyS.copyWith(
                    color: a.keptByHand != true && a.coveredTo == null
                        ? TokenColors.statusWarning
                        : TokenColors.textMuted,
                  ),
                ),
              ],
            ),
          ],
        ],
      ),
    );
  }

  static String _state(AppLocalizations l10n, MoneyAccountView a) {
    final covered = DateTime.tryParse(a.coveredTo ?? '');
    if (a.keptByHand == true) {
      return a.balanceCents == null
          ? l10n.moneyTypedRecords
          : moneyWhole(a.balanceCents);
    }
    if (covered == null) return l10n.moneyNotLoaded;
    final to = l10n.moneyCoveredTo(_day.format(covered));
    return a.balanceCents == null ? to : '${moneyWhole(a.balanceCents)} · $to';
  }
}

/// The last weeks' records, newest first.
class _Records extends StatelessWidget {
  const _Records({required this.records, required this.categories});

  final List<MoneyTransactionView>? records;
  final Map<String?, String> categories;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final records = this.records;
    if (records == null) {
      return const Center(child: CircularProgressIndicator());
    }
    if (records.isEmpty) {
      return GlassCard(
        child: Text(
          l10n.moneyNoRecords,
          style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
        ),
      );
    }
    return GlassCard(
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          for (final (i, r) in records.indexed) ...[
            if (i > 0) const Divider(height: 1),
            ListTile(
              title: Text(
                r.description ?? '',
                maxLines: 1,
                overflow: TextOverflow.ellipsis,
              ),
              subtitle: Text(
                [
                  _day.format(
                    DateTime.tryParse(r.occurredOn ?? '') ?? DateTime(2000),
                  ),
                  if (r.transfer == true)
                    l10n.moneyTransfer
                  else
                    categories[r.categoryId] ?? l10n.moneyUncategorised,
                  if (r.pending == true) l10n.moneyPending,
                ].join(' · '),
              ),
              trailing: Text(
                moneyExact(r.amountCents),
                style: TokenText.body.copyWith(
                  color: (r.amountCents ?? 0) > 0
                      ? TokenColors.statusGood
                      : TokenColors.textPrimary,
                ),
              ),
            ),
          ],
        ],
      ),
    );
  }
}
