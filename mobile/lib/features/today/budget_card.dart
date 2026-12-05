import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/section_label.dart';
import '../stats/stats_format.dart';
import 'energy_budget.dart';
import 'holding_steady.dart';

/// The colour for how the day is going against its budget (DESIGN.md
/// `BudgetCard`): `status.good` on track, then `status.behind` running to
/// `status.error` as being over the budget eats into the target deficit.
Color budgetColour(EnergyBudget budget) => switch (budget.status) {
  DayBudgetStatus.onTrack => TokenColors.statusGood,
  _ => Color.lerp(
    TokenColors.statusBehind,
    TokenColors.statusError,
    budget.severity,
  )!,
};

/// Today's calories left and target deficit (FR-TRD-07): the kcal left in the
/// day's budget in its status colour, with an icon and words, a bar of eaten
/// against the budget, and the target deficit. Tapping it opens the sum.
///
/// Someone holding steady (NFR-UX-12) sees the same sums and statuses in
/// other words: "Holding steady" for a target deficit of zero, and how far
/// over or under level the day is, never a deficit.
class BudgetCard extends StatefulWidget {
  const BudgetCard({
    super.key,
    required this.day,
    required this.partial,
    this.hero = false,
    this.holding = false,
  });

  final DayResponse day;

  /// Holding steady: a target deficit of zero, or a goal to hold a weight
  /// ([isHoldingSteady]).
  final bool holding;

  /// The first card on Today, with the hero glow (app review,
  /// recommendation 11).
  final bool hero;

  /// The day is still open, so the burn and the budget will still rise.
  final bool partial;

  @override
  State<BudgetCard> createState() => _BudgetCardState();
}

class _BudgetCardState extends State<BudgetCard> {
  bool _open = false;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    if (widget.day.out == null) return const SizedBox.shrink();
    final budget = EnergyBudget.of(widget.day);
    if (budget == null) return const _NoTarget();

    final colour = budgetColour(budget);
    final left = budget.left;
    final holding = widget.holding;
    final (statusText, icon) = _status(l10n, budget);
    final amount = StatsFormat.whole(left.abs());

    return GlassCard(
      hero: widget.hero,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Semantics(
            container: true,
            button: true,
            expanded: _open,
            label: left >= 0
                ? l10n.budgetSemanticsLeft(
                    amount,
                    StatsFormat.whole(budget.budget),
                    statusText,
                  )
                : l10n.budgetSemanticsOver(
                    amount,
                    StatsFormat.whole(budget.budget),
                    statusText,
                  ),
            child: InkWell(
              key: const ValueKey('budgetCard'),
              onTap: () => setState(() => _open = !_open),
              borderRadius: BorderRadius.circular(TokenRadius.chip),
              child: ExcludeSemantics(
                child: _summary(
                  l10n,
                  budget,
                  colour: colour,
                  statusText: statusText,
                  icon: icon,
                  amount: amount,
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
                    padding: const EdgeInsets.only(top: TokenSpace.s12),
                    child: _Breakdown(
                      budget: budget,
                      partial: widget.partial,
                      holding: holding,
                    ),
                  )
                : const SizedBox(width: double.infinity),
          ),
        ],
      ),
    );
  }

  Widget _summary(
    AppLocalizations l10n,
    EnergyBudget budget, {
    required Color colour,
    required String statusText,
    required IconData icon,
    required String amount,
  }) => Column(
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      Row(
        children: [
          SectionLabel(l10n.budgetTitle),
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
          _StatusChip(text: statusText, icon: icon, colour: colour),
        ],
      ),
      const SizedBox(height: TokenSpace.s8),
      Row(
        crossAxisAlignment: CrossAxisAlignment.baseline,
        textBaseline: TextBaseline.alphabetic,
        children: [
          Text(
            amount,
            key: const ValueKey('budgetLeft'),
            style: TokenText.displayL.copyWith(color: colour),
          ),
          const SizedBox(width: TokenSpace.s8),
          Text(
            _unit(l10n, budget.left),
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
        ],
      ),
      const SizedBox(height: TokenSpace.s10),
      _BudgetBar(budget: budget, colour: colour),
      const SizedBox(height: TokenSpace.s10),
      Text(
        l10n.budgetLine(
          StatsFormat.whole(budget.budget),
          StatsFormat.whole(budget.eaten),
        ),
        style: TokenText.bodyS.copyWith(color: TokenColors.textPrimary),
      ),
      const SizedBox(height: 2),
      Text(
        '${_target(l10n, budget)} · ${_deficitText(l10n, budget.deficit)}',
        style: TokenText.caption.copyWith(color: TokenColors.textMuted),
      ),
    ],
  );

  (String, IconData) _status(AppLocalizations l10n, EnergyBudget budget) =>
      switch (budget.status) {
        DayBudgetStatus.onTrack => (
          l10n.budgetOnTrack,
          LucideIcons.circleCheck,
        ),
        // There's no target deficit to fall behind when holding steady.
        DayBudgetStatus.behind => (
          widget.holding ? l10n.budgetHoldingBehind : l10n.budgetBehind,
          LucideIcons.triangleAlert,
        ),
        DayBudgetStatus.over => (l10n.budgetOver, LucideIcons.circleAlert),
      };

  String _unit(AppLocalizations l10n, num left) {
    if (left < 0) return l10n.budgetKcalOver;
    return widget.partial ? l10n.budgetKcalLeft : l10n.budgetKcalUnder;
  }

  String _deficitText(AppLocalizations l10n, num deficit) {
    // Holding steady: the day against level, as a balance (surplus positive).
    if (widget.holding) {
      final level = levelInWords(l10n, -deficit);
      return widget.partial
          ? l10n.budgetOnCourseLevel(level)
          : l10n.budgetDayLevel(level);
    }
    if (widget.partial) {
      return deficit >= 0
          ? l10n.budgetOnCourseDeficit(StatsFormat.whole(deficit))
          : l10n.budgetOnCourseSurplus(StatsFormat.whole(-deficit));
    }
    return deficit >= 0
        ? l10n.budgetDayDeficit(StatsFormat.whole(deficit))
        : l10n.budgetDaySurplus(StatsFormat.whole(-deficit));
  }

  String _target(AppLocalizations l10n, EnergyBudget budget) {
    if (budget.basis == BudgetBasis.intakeLimit) {
      return l10n.budgetFromLimit(StatsFormat.whole(budget.budget));
    }
    return widget.holding
        ? l10n.budgetHolding
        : l10n.budgetTargetDeficit(StatsFormat.whole(budget.targetDeficit));
  }
}

/// An icon and words beside the colour, so colour is never the only signal.
class _StatusChip extends StatelessWidget {
  const _StatusChip({
    required this.text,
    required this.icon,
    required this.colour,
  });

  final String text;
  final IconData icon;
  final Color colour;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(
        horizontal: TokenSpace.s10,
        vertical: TokenSpace.s4,
      ),
      decoration: BoxDecoration(
        color: colour.withValues(alpha: 0.14),
        borderRadius: BorderRadius.circular(TokenRadius.pill),
        border: Border.all(color: colour.withValues(alpha: 0.5)),
      ),
      child: Row(
        mainAxisSize: MainAxisSize.min,
        children: [
          Icon(icon, size: 14, color: colour),
          const SizedBox(width: TokenSpace.s4),
          Text(
            text,
            style: TokenText.caption.copyWith(
              color: colour,
              fontWeight: FontWeight.w600,
            ),
          ),
        ],
      ),
    );
  }
}

/// Eaten against the budget: the fill in the status colour over an outlined
/// track, with the budget as a marker once eating has gone past it.
class _BudgetBar extends StatelessWidget {
  const _BudgetBar({required this.budget, required this.colour});

  final EnergyBudget budget;
  final Color colour;

  @override
  Widget build(BuildContext context) {
    final full = [
      budget.budget,
      budget.eaten,
      1.0,
    ].reduce((a, b) => a > b ? a : b);
    final eaten = (budget.eaten / full).clamp(0.0, 1.0);
    final mark = (budget.budget / full).clamp(0.0, 1.0);
    return LayoutBuilder(
      builder: (context, constraints) {
        final width = constraints.maxWidth;
        return SizedBox(
          height: 22,
          child: Stack(
            alignment: Alignment.centerLeft,
            children: [
              Container(
                height: 12,
                decoration: BoxDecoration(
                  color: TokenColors.surfaceTrack,
                  borderRadius: BorderRadius.circular(TokenRadius.pill),
                  border: Border.all(color: TokenColors.borderGlass),
                ),
              ),
              Container(
                width: width * eaten,
                height: 12,
                decoration: BoxDecoration(
                  color: colour,
                  borderRadius: BorderRadius.circular(TokenRadius.pill),
                ),
              ),
              if (budget.eaten > budget.budget && budget.budget > 0)
                Positioned(
                  left: (width * mark - 2).clamp(0.0, width - 4),
                  child: Container(
                    width: 4,
                    height: 22,
                    decoration: BoxDecoration(
                      color: TokenColors.textPrimary,
                      borderRadius: BorderRadius.circular(2),
                      border: Border.all(color: TokenColors.bgDeep),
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

/// The sum behind the budget, opened by tapping the card.
class _Breakdown extends StatelessWidget {
  const _Breakdown({
    required this.budget,
    required this.partial,
    required this.holding,
  });

  final EnergyBudget budget;
  final bool partial;
  final bool holding;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    Widget row(String label, String value, {bool strong = false}) => Padding(
      padding: const EdgeInsets.symmetric(vertical: 3),
      child: Row(
        children: [
          Expanded(
            child: Text(
              label,
              style: TokenText.bodyS.copyWith(
                color: strong ? TokenColors.textPrimary : TokenColors.textMuted,
              ),
            ),
          ),
          Text(
            '$value ${l10n.kcal}',
            style: strong
                ? TokenText.displayM.copyWith(fontSize: 16)
                : TokenText.bodyS,
          ),
        ],
      ),
    );
    final left = budget.left;
    // Holding steady on a target deficit of zero: nothing comes off the burn,
    // so there's no deficit row, only a note saying why.
    final holdingAtZero = holding && budget.basis == BudgetBasis.deficit;
    final notes = [
      if (holdingAtZero) l10n.budgetHoldingNote,
      if (partial) l10n.budgetRisesNote,
    ];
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
          row(
            partial ? l10n.budgetBurnSoFar : l10n.budgetBurn,
            StatsFormat.whole(budget.burn),
          ),
          if (!holdingAtZero)
            row(
              budget.basis == BudgetBasis.deficit
                  ? l10n.budgetLessTarget
                  : holding
                  ? l10n.budgetLimitBelowBurn
                  : l10n.budgetLessImplied,
              '− ${StatsFormat.whole(budget.targetDeficit)}',
            ),
          row(
            l10n.budgetBudget,
            StatsFormat.whole(budget.budget),
            strong: true,
          ),
          row(l10n.eaten, '− ${StatsFormat.whole(budget.eaten)}'),
          row(
            left >= 0 ? l10n.budgetLeft : l10n.macroOver,
            StatsFormat.whole(left.abs()),
            strong: true,
          ),
          for (final note in notes) ...[
            const SizedBox(height: TokenSpace.s8),
            Text(
              note,
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
          ],
        ],
      ),
    );
  }
}

/// No target deficit or calorie limit yet: say how to get the budget.
class _NoTarget extends StatelessWidget {
  const _NoTarget();

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return GlassCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SectionLabel(l10n.budgetTitle),
          const SizedBox(height: TokenSpace.s8),
          Text(
            l10n.budgetNoTarget,
            style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
          ),
          TextButton(
            onPressed: () => context.push(AppRoutes.yourCoach),
            child: Text(l10n.budgetSetTarget),
          ),
        ],
      ),
    );
  }
}
