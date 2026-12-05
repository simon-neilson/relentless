import 'dart:async';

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
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../log/log_date.dart';
import '../stats/stats_format.dart';
import '../today/goals_card.dart';
import '../train/live_session.dart';
import '../train/session_kinds_providers.dart';
import 'money_data.dart';
import 'money_screen.dart';

/// The totals a money check-in records with its session (FR-MON-13), by the
/// key the starter type gives them. A type without one simply doesn't get it.
const checkInReviewedTotal = 'records_reviewed';
const checkInCategorisedTotal = 'records_categorised';

/// The session type [typeId] names, when its category shows Money above its
/// sessions (FR-MON-13): its sessions are money check-ins. Found by the
/// category's panel, never by a name.
SessionTypeView? moneyCheckInType(WidgetRef ref, String? typeId) {
  if (typeId == null) return null;
  for (final c
      in ref.watch(sessionCategoriesProvider).value ??
          const <SessionCategoryView>[]) {
    if (c.panel != moneyPanel) continue;
    for (final t in c.types ?? const <SessionTypeView>[]) {
      if (t.id == typeId) return t;
    }
  }
  return null;
}

/// The type a check-in started from Money is: the first live one in the
/// category that shows Money. Null when there's none, such as with Money's
/// category archived.
SessionTypeView? moneyCheckInStarter(WidgetRef ref) {
  for (final c
      in ref.watch(sessionCategoriesProvider).value ??
          const <SessionCategoryView>[]) {
    if (c.panel != moneyPanel || c.archived == true) continue;
    for (final t in c.types ?? const <SessionTypeView>[]) {
      if (t.archived != true && t.id != null) return t;
    }
  }
  return null;
}

/// Starts a money check-in session of [type] and opens it (FR-MON-13).
Future<void> startMoneyCheckIn(
  BuildContext context,
  WidgetRef ref,
  SessionTypeView type,
) async {
  final l10n = AppLocalizations.of(context);
  final router = GoRouter.of(context);
  final messenger = ScaffoldMessenger.of(context);
  try {
    final id = await ref
        .read(liveSessionProvider.notifier)
        .startFree(type.name ?? l10n.moneyCheckInStart, sessionTypeId: type.id);
    unawaited(router.push(AppRoutes.trainSession(id)));
  } on Object catch (error) {
    messenger.showSnackBar(
      SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
    );
  }
}

/// What this check-in has done so far: the records it confirmed, and of
/// those, the ones that had no category before.
class CheckInTally {
  const CheckInTally({
    this.workoutId,
    this.reviewed = const {},
    this.categorised = const {},
  });

  final String? workoutId;
  final Set<String> reviewed;
  final Set<String> categorised;

  /// The figures to record with the session, for the totals its type has.
  Map<String, num> totalsFor(Iterable<String> keys) => {
    if (keys.contains(checkInReviewedTotal))
      checkInReviewedTotal: reviewed.length,
    if (keys.contains(checkInCategorisedTotal))
      checkInCategorisedTotal: categorised.length,
  };
}

/// The check-in under way. One session runs at a time, so one tally does;
/// a different session starts it again.
final checkInTallyProvider =
    NotifierProvider<CheckInTallyNotifier, CheckInTally>(
      CheckInTallyNotifier.new,
    );

class CheckInTallyNotifier extends Notifier<CheckInTally> {
  @override
  CheckInTally build() => const CheckInTally();

  /// The tally for [workoutId], empty if it's a different session's.
  CheckInTally of(String workoutId) =>
      state.workoutId == workoutId ? state : CheckInTally(workoutId: workoutId);

  void reviewed(String workoutId, String recordId, {required bool wasNew}) {
    final now = of(workoutId);
    state = CheckInTally(
      workoutId: workoutId,
      reviewed: {...now.reviewed, recordId},
      categorised: wasNew ? {...now.categorised, recordId} : now.categorised,
    );
  }
}

/// This money month's records that wait for a look: not confirmed, and not
/// a transfer between your own accounts. Read once when the check-in opens,
/// so those confirmed stay in the list, ticked.
/// Asks the coach, once a check-in, to suggest categories for records no
/// rule placed (FR-MON-05), so they arrive with one to confirm. Nothing is
/// sent while Coach can see your money is off; a failure suggests nothing.
final checkInSuggestionsProvider = FutureProvider.autoDispose<void>((
  ref,
) async {
  try {
    await ref.watch(apiProvider).money.postMoneySuggestions();
  } on Object {
    // The records stay on To review, uncategorised.
  }
});

final checkInRecordsProvider =
    FutureProvider.autoDispose<List<MoneyTransactionView>>((ref) async {
      await ref.watch(checkInSuggestionsProvider.future);
      final summary = await ref.watch(moneySummaryProvider.future);
      final from = DateTime.tryParse(summary.from ?? '');
      final to = DateTime.tryParse(summary.to ?? '');
      if (from == null || to == null) return const [];
      final today = DateUtils.dateOnly(ref.read(clockProvider)());
      final response = await ref
          .watch(apiProvider)
          .money
          .getMoneyTransactions(
            from: ApiDate.of(from),
            to: ApiDate.of(to.isAfter(today) ? today : to),
          );
      return [
        for (final t in response.transactions ?? const <MoneyTransactionView>[])
          if (t.categoryConfirmed != true && t.transfer != true) t,
      ];
    });

/// A money check-in (FR-MON-13), shown in place of exercises while its
/// session runs: the records to review, the budget's lines that are behind
/// and your saving goals, then what was done. Finishing the session records
/// how many records it reviewed and categorised.
class MoneyCheckIn extends ConsumerWidget {
  const MoneyCheckIn({super.key, required this.workoutId});

  final String workoutId;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final tally = ref.watch(checkInTallyProvider);
    final done = tally.workoutId == workoutId
        ? tally
        : CheckInTally(workoutId: workoutId);
    final today = isoDate(todayBy(ref.watch(clockProvider)));
    final goals = moneyGoalsOf(ref, today);
    final budget = moneyBudgetOf(goals);
    final behind = [
      for (final part in budget?.parts ?? const <GoalPart>[])
        if (part.status == GoalPartStatus.behind ||
            part.status == GoalPartStatus.offTrack)
          part,
    ];
    final saving = [
      for (final g in goals)
        if (g != budget && !(g.metric?.startsWith('money.budget.') ?? false)) g,
    ];
    const gap = SizedBox(height: TokenLayout.cardGap);
    final muted = TokenText.bodyS.copyWith(color: TokenColors.textMuted);
    return ListView(
      key: const ValueKey('moneyCheckIn'),
      padding: const EdgeInsets.fromLTRB(
        TokenLayout.screenPaddingX,
        TokenSpace.s8,
        TokenLayout.screenPaddingX,
        // Room for the dock.
        TokenSpace.s24 * 4,
      ),
      children: [
        SectionLabel(l10n.moneyCheckInReview),
        const SizedBox(height: TokenSpace.s8),
        switch (ref.watch(checkInRecordsProvider)) {
          AsyncData(:final value) when value.isEmpty => GlassCard(
            child: Text(l10n.moneyCheckInNothingToReview, style: muted),
          ),
          AsyncData(:final value) => GlassCard(
            padding: EdgeInsets.zero,
            child: Column(
              children: [
                for (final (i, record) in value.indexed) ...[
                  if (i > 0) const Divider(height: 1),
                  _ReviewRow(
                    workoutId: workoutId,
                    record: record,
                    done: done.reviewed.contains(record.id),
                  ),
                ],
              ],
            ),
          ),
          AsyncError(:final error) => GlassCard(
            child: Text(ApiProblem.from(error).message(l10n), style: muted),
          ),
          _ => const Center(child: CircularProgressIndicator()),
        },
        gap,
        SectionLabel(l10n.moneyCheckInBehind),
        const SizedBox(height: TokenSpace.s8),
        GlassCard(
          child: behind.isEmpty
              ? Text(
                  budget == null
                      ? l10n.moneyCheckInNoBudget
                      : l10n.moneyCheckInNothingBehind,
                  style: muted,
                )
              : Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    for (final part in behind)
                      Padding(
                        padding: const EdgeInsets.symmetric(
                          vertical: TokenSpace.s4,
                        ),
                        child: Row(
                          children: [
                            Expanded(
                              child: Text(
                                part.name ?? '',
                                style: TokenText.body,
                              ),
                            ),
                            Text(
                              l10n.moneyCheckInOfLimit(
                                moneyWhole((part.value ?? 0) * 100),
                                moneyWhole((part.target ?? 0) * 100),
                              ),
                              style: TokenText.bodyS.copyWith(
                                color: TokenColors.statusWarning,
                              ),
                            ),
                          ],
                        ),
                      ),
                  ],
                ),
        ),
        if (saving.isNotEmpty) ...[
          gap,
          SectionLabel(l10n.moneyCheckInSaving),
          const SizedBox(height: TokenSpace.s8),
          GlassCard(
            child: Column(
              children: [
                for (final g in saving)
                  Padding(
                    padding: const EdgeInsets.symmetric(
                      vertical: TokenSpace.s4,
                    ),
                    child: Row(
                      children: [
                        Expanded(
                          child: Text(g.name ?? '', style: TokenText.body),
                        ),
                        Text(
                          goalStatusLabel(l10n, g.status),
                          style: TokenText.bodyS.copyWith(
                            color: goalStatusColour(g.status, g.severity),
                          ),
                        ),
                      ],
                    ),
                  ),
              ],
            ),
          ),
        ],
        gap,
        GlassCard(
          child: Row(
            children: [
              const Icon(LucideIcons.circleCheck),
              const SizedBox(width: TokenSpace.s12),
              Expanded(
                child: Text(
                  l10n.moneyCheckInDone(
                    done.reviewed.length,
                    done.categorised.length,
                  ),
                  key: const ValueKey('moneyCheckInDone'),
                  style: TokenText.body,
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

/// One record to look at: its category to confirm or change.
class _ReviewRow extends ConsumerStatefulWidget {
  const _ReviewRow({
    required this.workoutId,
    required this.record,
    required this.done,
  });

  final String workoutId;
  final MoneyTransactionView record;
  final bool done;

  @override
  ConsumerState<_ReviewRow> createState() => _ReviewRowState();
}

class _ReviewRowState extends ConsumerState<_ReviewRow> {
  late String? _category = widget.record.categoryId;
  bool _saving = false;

  Future<void> _confirm() async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    final category = _category;
    final id = widget.record.id;
    if (category == null || id == null) return;
    setState(() => _saving = true);
    try {
      await ref
          .read(apiProvider)
          .money
          .patchMoneyTransactionsById(
            id: id,
            body: MoneyTransactionRequest(categoryId: category),
          );
      ref
          .read(checkInTallyProvider.notifier)
          .reviewed(
            widget.workoutId,
            id,
            wasNew: widget.record.categoryId == null,
          );
      ref.invalidate(moneySummaryProvider);
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final record = widget.record;
    final out = (record.amountCents ?? 0) < 0;
    final categories = [
      for (final c
          in ref.watch(moneyCategoriesProvider).value ??
              const <MoneyCategoryView>[])
        if (c.archived != true &&
            c.id != null &&
            c.kind == (out ? 'SPENDING' : 'INCOME'))
          c,
    ];
    final day = DateTime.tryParse(record.occurredOn ?? '');
    return Padding(
      padding: const EdgeInsets.all(TokenSpace.s16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  record.description ?? '',
                  style: TokenText.body,
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                ),
              ),
              Text(moneyExact(record.amountCents), style: TokenText.body),
            ],
          ),
          if (day != null)
            Text(
              DateFormat('EEE d MMM').format(day),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          const SizedBox(height: TokenSpace.s8),
          Row(
            children: [
              Expanded(
                child: DropdownButtonFormField<String>(
                  initialValue: categories.any((c) => c.id == _category)
                      ? _category
                      : null,
                  isExpanded: true,
                  decoration: InputDecoration(
                    labelText: l10n.moneyRecordCategory,
                  ),
                  items: [
                    for (final c in categories)
                      DropdownMenuItem(
                        value: c.id,
                        child: Text(
                          c.name ?? '',
                          overflow: TextOverflow.ellipsis,
                        ),
                      ),
                  ],
                  onChanged: widget.done
                      ? null
                      : (value) => setState(() => _category = value),
                ),
              ),
              const SizedBox(width: TokenSpace.s8),
              if (widget.done)
                Icon(
                  LucideIcons.check,
                  color: TokenColors.statusGood,
                  semanticLabel: l10n.moneyCheckInConfirmed,
                )
              else
                TextButton(
                  onPressed: _saving || _category == null ? null : _confirm,
                  child: Text(l10n.moneyCheckInConfirm),
                ),
            ],
          ),
        ],
      ),
    );
  }
}
