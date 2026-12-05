import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/stats_format.dart';
import '../today/goals_data.dart';
import '../today/milestones.dart';
import 'goal_page_data.dart';

/// To check on Today (FR-TRD-16), under Your goals in the Goals layout: the
/// things already waiting on the person's answer, each answered with a tap
/// where it can be. At most three show, with See all past that, and with
/// nothing to check the card isn't there. Leaving an item changes nothing.
// INTEGRATION(to-check): Edit Today can hide the card (FR-TRD-16), once the
// layout has a key for it.
class ToCheckCard extends ConsumerStatefulWidget {
  const ToCheckCard({super.key, required this.date});

  /// The day, as the API writes it.
  final String date;

  @override
  ConsumerState<ToCheckCard> createState() => _ToCheckCardState();
}

class _ToCheckCardState extends ConsumerState<ToCheckCard> {
  static const _shown = 3;
  bool _all = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final items =
        ref.watch(todayChecksProvider(widget.date)).value?.items ??
        const <TodayCheck>[];
    if (items.isEmpty) return const SizedBox.shrink();
    final shown = _all ? items : items.take(_shown).toList();
    return GlassCard(
      child: Column(
        key: const ValueKey('toCheck'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.toCheckTitle),
          for (final item in shown) _Item(item: item),
          if (!_all && items.length > _shown)
            TextButton(
              key: const ValueKey('toCheckSeeAll'),
              onPressed: () => setState(() => _all = true),
              child: Text(l10n.toCheckSeeAll(items.length)),
            ),
        ],
      ),
    );
  }
}

class _Item extends ConsumerWidget {
  const _Item({required this.item});

  final TodayCheck item;

  /// Confirms a suggested goal, or a change to one, or says no to it (D78).
  /// A change confirmed updates the goal it changes.
  Future<void> _decide(
    BuildContext context,
    WidgetRef ref,
    String id,
    int version,
    UpdateTargetRequestStatus answer,
  ) async {
    final l10n = AppLocalizations.of(context);
    final messenger = ScaffoldMessenger.of(context);
    try {
      await ref
          .read(apiProvider)
          .targets
          .patchContextTargetsById(
            id: id,
            body: UpdateTargetRequest(expectedVersion: version, status: answer),
          );
    } on Object catch (error) {
      messenger.showSnackBar(
        SnackBar(content: Text(ApiProblem.from(error).message(l10n))),
      );
    }
    ref.read(goalsChangedProvider.notifier).changed();
  }

  static final _day = DateFormat('d MMM', 'en_AU');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // The API's nullable goal, as the goal the rest of the app reads.
    final goal = item.goal == null
        ? null
        : GoalProgress.fromJson(item.goal!.toJson());
    return Padding(
      key: ValueKey('toCheck-${item.key}'),
      padding: const EdgeInsets.only(top: TokenSpace.s10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          InkWell(
            onTap: switch ((goal?.id, item.target?.sectionId)) {
              (final id?, _) => () => context.push(AppRoutes.goal(id)),
              (_, final section?) => () => context.push(
                AppRoutes.coachSection(section),
              ),
              _ => null,
            },
            child: Text(_text(l10n, goal?.name ?? ''), style: TokenText.bodyS),
          ),
          Wrap(
            spacing: TokenSpace.s4,
            children: _buttons(context, ref, l10n, goal),
          ),
        ],
      ),
    );
  }

  String _text(AppLocalizations l10n, String name) => switch (item.kind) {
    TodayCheckKind.goalReached => l10n.toCheckGoalReached(name),
    TodayCheckKind.goalDatePassed => l10n.toCheckGoalDatePassed(name),
    TodayCheckKind.milestonePassed => l10n.toCheckMilestonePassed(name),
    TodayCheckKind.draft => l10n.toCheckDraft(item.title ?? ''),
    TodayCheckKind.goalToConfirm => switch (item.replaces?.summary) {
      final was? => l10n.toCheckGoalChanged(item.target?.summary ?? '', was),
      null => l10n.toCheckGoalNew(
        item.target?.summary ?? '',
        item.target?.sectionTitle ?? '',
      ),
    },
    _ => l10n.toCheckCoach(
      item.day == null ? '' : _day.format(ApiDate.parse(item.day!)),
    ),
  };

  List<Widget> _buttons(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    GoalProgress? goal,
  ) => [
    if (goal != null)
      for (final action in item.actions ?? const <TodayCheckActionsItem>[])
        _goalButton(context, ref, l10n, goal, action),
    if (item.draftId case final id?)
      TextButton(
        key: ValueKey('toCheck-${item.key}-review'),
        onPressed: () => context.push(AppRoutes.logDraft(id)),
        child: Text(l10n.toCheckReview),
      ),
    if (item.target case TodayCheckTarget(:final id?, :final version))
      for (final (answer, label) in [
        (UpdateTargetRequestStatus.confirmed, l10n.toCheckConfirm),
        (UpdateTargetRequestStatus.rejected, l10n.toCheckNoThanks),
      ])
        TextButton(
          key: ValueKey('toCheck-${item.key}-${answer.value}'),
          onPressed: () => _decide(context, ref, id, version ?? 1, answer),
          child: Text(label),
        ),
    if (item.kind == TodayCheckKind.coachQuestion && item.day != null)
      TextButton(
        key: ValueKey('toCheck-${item.key}-answer'),
        onPressed: () => context.push(AppRoutes.logDay(item.day!)),
        child: Text(l10n.toCheckAnswer),
      ),
  ];

  Widget _goalButton(
    BuildContext context,
    WidgetRef ref,
    AppLocalizations l10n,
    GoalProgress goal,
    TodayCheckActionsItem action,
  ) {
    final answer = GoalProgressActionsItem.fromJson(action.value);
    return TextButton(
      key: ValueKey('toCheck-${item.key}-${action.value}'),
      onPressed: () => answerGoal(context, ref, goal, answer),
      child: Text(GoalActions.label(l10n, answer)),
    );
  }
}
