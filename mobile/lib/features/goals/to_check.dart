import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:intl/intl.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/stats_format.dart';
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

  static final _day = DateFormat('d MMM', 'en_AU');

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    // The API's nullable goal, as the goal the rest of the app reads.
    final goal = item.goal == null
        ? null
        : GoalProgress.fromJson(item.goal!.toJson());
    final name = goal?.name ?? '';
    final text = switch (item.kind) {
      TodayCheckKind.goalReached => l10n.toCheckGoalReached(name),
      TodayCheckKind.goalDatePassed => l10n.toCheckGoalDatePassed(name),
      TodayCheckKind.milestonePassed => l10n.toCheckMilestonePassed(name),
      TodayCheckKind.draft => l10n.toCheckDraft(item.title ?? ''),
      _ => l10n.toCheckCoach(
        item.day == null ? '' : _day.format(ApiDate.parse(item.day!)),
      ),
    };
    final buttons = <Widget>[
      if (goal != null)
        for (final action in item.actions ?? const <TodayCheckActionsItem>[])
          TextButton(
            key: ValueKey('toCheck-${item.key}-${action.value}'),
            onPressed: () => answerGoal(
              context,
              ref,
              goal,
              GoalProgressActionsItem.fromJson(action.value),
            ),
            child: Text(
              GoalActions.label(
                l10n,
                GoalProgressActionsItem.fromJson(action.value),
              ),
            ),
          ),
      if (item.draftId case final id?)
        TextButton(
          key: ValueKey('toCheck-${item.key}-review'),
          onPressed: () => context.push(AppRoutes.logDraft(id)),
          child: Text(l10n.toCheckReview),
        ),
      if (item.kind == TodayCheckKind.coachQuestion && item.day != null)
        TextButton(
          key: ValueKey('toCheck-${item.key}-answer'),
          onPressed: () => context.push(AppRoutes.logDay(item.day!)),
          child: Text(l10n.toCheckAnswer),
        ),
    ];
    return Padding(
      key: ValueKey('toCheck-${item.key}'),
      padding: const EdgeInsets.only(top: TokenSpace.s10),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          InkWell(
            onTap: goal?.id == null
                ? null
                : () => context.push(AppRoutes.goal(goal!.id!)),
            child: Text(text, style: TokenText.bodyS),
          ),
          Wrap(spacing: TokenSpace.s4, children: buttons),
        ],
      ),
    );
  }
}
