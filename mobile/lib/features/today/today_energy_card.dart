import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../core/clock.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/gradient_text.dart';
import '../../ui/glass_card.dart';
import '../stats/balance_words.dart';
import '../stats/show_working.dart';
import '../stats/stats_format.dart';
import 'energy_budget.dart';
import 'energy_steps.dart';
import 'energy_steps_chart.dart';
import 'holding_steady.dart';
import 'today_data.dart';

/// The energy card on Today (FR-TRD-01): the balance, and the steps that
/// made it. On a day that's still
/// open, Estimated BMR builds up through the day ([bmrShareAt]), so the burn
/// and the balance are to the current minute rather than the whole day's.
class EnergyCard extends ConsumerWidget {
  const EnergyCard({
    super.key,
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
    var share = 1.0;
    if (day.partial) {
      ref.watch(minuteTickProvider);
      share = bmrShareAt(date, ref.watch(clockProvider)());
    }
    final figures = EnergyFigures.of(day, share);
    return GlassCard(
      hero: hero,
      child: Column(
        children: [
          _Headline(
            day: day,
            date: date,
            balance: figures.balance,
            holding: holding,
          ),
          const SizedBox(height: TokenSpace.s12),
          _Steps(day: day, date: date, figures: figures, holding: holding),
          if (day.balanceSmoothed case final smoothed?) ...[
            const SizedBox(height: TokenSpace.s12),
            _SmoothedLine(smoothed: smoothed, date: date, holding: holding),
          ],
        ],
      ),
    );
  }
}

/// The day's energy figures as Today shows them, with Estimated BMR counted
/// only as far as [share] of the day: the server's out and balance count the
/// whole day's BMR, so the part not yet burnt is taken off.
class EnergyFigures {
  const EnergyFigures({
    required this.share,
    required this.intake,
    required this.out,
    required this.balance,
    required this.fullBmr,
    required this.bmrSoFar,
  });

  factory EnergyFigures.of(DayResponse day, double share) {
    final fullBmr = day.estimatedBmr?.value?.toDouble();
    final notYet = fullBmr == null ? 0.0 : fullBmr * (1 - share);
    return EnergyFigures(
      share: share,
      intake: day.intake?.kcal,
      out: day.out == null ? null : day.out! - notYet,
      balance: day.balance == null ? null : day.balance! + notYet,
      fullBmr: fullBmr,
      bmrSoFar: fullBmr == null ? null : fullBmr * share,
    );
  }

  /// How much of the day's Estimated BMR is burnt so far: 1 for a closed day.
  final double share;
  final num? intake;
  final num? out;
  final num? balance;
  final double? fullBmr;
  final double? bmrSoFar;
}

/// The caption beside the balance: which way it goes, so far on an open
/// day, and as level, over or under when [holding] steady (NFR-UX-12).
String balanceCaption(
  AppLocalizations l10n,
  num? balance, {
  required bool partial,
  required bool holding,
}) {
  if (balance == null) {
    return partial ? l10n.balanceSoFar : l10n.balanceCaption;
  }
  if (holding) return _levelCaption(l10n, balance, partial: partial);
  return switch ((balance > 0, partial)) {
    (true, true) => l10n.balanceSurplusSoFar,
    (false, true) => l10n.balanceDeficitSoFar,
    (true, false) => l10n.balanceSurplusCaption,
    (false, false) => l10n.balanceDeficitCaption,
  };
}

/// Whether the card shows [balance] as a surplus the person isn't aiming for,
/// in red: a surplus, unless they're holding steady (over level is still
/// level's business, NFR-UX-12) or their target deficit is negative, so a
/// surplus is the plan.
bool isUnplannedSurplus(
  DayResponse day,
  num? balance, {
  required bool holding,
}) {
  if (balance == null || balance <= 0 || holding) return false;
  final budget = EnergyBudget.of(day);
  return !(budget != null &&
      budget.basis == BudgetBasis.deficit &&
      budget.targetDeficit < 0);
}

/// Level, over or under, for someone holding steady (NFR-UX-12).
String _levelCaption(
  AppLocalizations l10n,
  num balance, {
  required bool partial,
}) => switch ((balance.round() == 0, balance > 0, partial)) {
  (true, _, true) => l10n.balanceLevelSoFar,
  (_, true, true) => l10n.balanceOverLevelSoFar,
  (_, _, true) => l10n.balanceUnderLevelSoFar,
  (true, _, false) => l10n.balanceLevelCaption,
  (_, true, false) => l10n.balanceOverLevelCaption,
  (_, _, false) => l10n.balanceUnderLevelCaption,
};

/// What the balance says aloud.
String balanceSpoken(
  AppLocalizations l10n,
  num? balance, {
  required bool holding,
}) {
  if (balance == null) return l10n.balanceNone;
  return l10n.balanceSemantics(
    StatsFormat.whole(balance.abs()),
    switch (balance) {
      _ when holding && balance.round() == 0 => l10n.holdLevel,
      _ when holding && balance > 0 => l10n.holdOverLevel,
      _ when holding => l10n.holdUnderLevel,
      _ when balance <= 0 => l10n.deficit,
      _ => l10n.surplus,
    },
  );
}

/// The note under Estimated BMR, and whether it's a warning: the few words its
/// Show the working sheet says beside the figure, which the server writes so
/// the two never differ (SPEC §5.3), and on an open day the whole day's
/// figure.
(String?, bool) bmrNote(
  AppLocalizations l10n,
  BmrView? bmr,
  EnergyFigures figures,
) {
  var note = bmr?.note;
  final warning = bmr?.lowConfidence ?? false;
  if (figures.share < 1 && figures.fullBmr != null) {
    final ofDay = l10n.bmrOfDay(StatsFormat.whole(figures.fullBmr));
    note = note == null ? ofDay : '$ofDay · $note';
  }
  return (note, warning);
}

/// The deficit the day aims for, as a mark on the steps: zero when [holding]
/// steady (NFR-UX-12), the target deficit when the budget comes from one, and
/// none otherwise.
double? stepsTarget(DayResponse day, {required bool holding}) {
  if (holding) return 0;
  final budget = EnergyBudget.of(day);
  return budget != null && budget.basis == BudgetBasis.deficit
      ? budget.targetDeficit
      : null;
}

/// The balance, large, with which way it goes and the target beside it. It
/// opens the balance's working.
class _Headline extends StatelessWidget {
  const _Headline({
    required this.day,
    required this.date,
    required this.balance,
    required this.holding,
  });

  final DayResponse day;
  final DateTime date;
  final num? balance;
  final bool holding;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final balance = this.balance;
    final surplus = isUnplannedSurplus(day, balance, holding: holding);
    // No sign on the number: the caption says which way it goes (app review,
    // recommendation 2).
    final value = StatsFormat.whole(balance?.abs());
    final target = stepsTarget(day, holding: holding);
    return Row(
      crossAxisAlignment: CrossAxisAlignment.baseline,
      textBaseline: TextBaseline.alphabetic,
      children: [
        Semantics(
          container: true,
          button: balance != null,
          label: balanceSpoken(l10n, balance, holding: holding),
          excludeSemantics: true,
          onTap: balance == null ? null : () => _working(context),
          child: GestureDetector(
            onTap: balance == null ? null : () => _working(context),
            child: Row(
              crossAxisAlignment: CrossAxisAlignment.baseline,
              textBaseline: TextBaseline.alphabetic,
              children: [
                if (surplus)
                  Text(
                    value,
                    style: TokenText.displayXL.copyWith(
                      color: TokenColors.statusError,
                    ),
                  )
                else
                  GradientText(value, style: TokenText.displayXL),
                const SizedBox(width: TokenSpace.s10),
                Text(
                  balanceCaption(
                    l10n,
                    balance,
                    partial: day.partial,
                    holding: holding,
                  ),
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
                ),
              ],
            ),
          ),
        ),
        if (target != null && !holding) ...[
          const SizedBox(width: TokenSpace.s8),
          Flexible(
            child: Text(
              l10n.energyTarget(StatsFormat.whole(target)),
              style: TokenText.bodyS.copyWith(color: TokenColors.textTarget),
            ),
          ),
        ],
      ],
    );
  }

  void _working(BuildContext context) =>
      showWorking(context, workingFor('energy.balance', on: date));
}

/// What made the balance, as steps (FR-TRD-01): eaten, the resting burn so
/// far and the active burn in its parts, then the balance and the target.
/// Each row opens what it's made of (FR-TRD-08). The resting burn's note
/// (SPEC §5.3), and on an open day the whole day's figure, sit under it.
class _Steps extends StatelessWidget {
  const _Steps({
    required this.day,
    required this.date,
    required this.figures,
    required this.holding,
  });

  final DayResponse day;
  final DateTime date;
  final EnergyFigures figures;
  final bool holding;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final parts = day.activeParts;
    final steps = EnergySteps.of(
      eaten: figures.intake,
      resting: figures.bmrSoFar,
      active: day.activeKcal,
      parts: parts == null
          ? null
          : (
              steps: parts.stepsKcal,
              workouts: parts.workoutsKcal,
              other: parts.otherKcal,
            ),
      balance: figures.balance,
      target: stepsTarget(day, holding: holding),
    );
    final (note, warning) = bmrNote(l10n, day.estimatedBmr, figures);
    void working(String figure) =>
        showWorking(context, workingFor(figure, on: date));
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        EnergyStepsChart(
          steps: steps,
          surplus: isUnplannedSurplus(day, figures.balance, holding: holding),
          holding: holding,
          onRow: (kind) => working(switch (kind) {
            EnergyStepKind.eaten => 'energy.intake',
            EnergyStepKind.resting => 'bmr.estimate',
            _ => 'energy.active',
          }),
          onBalance: figures.balance == null
              ? null
              : () => working('energy.balance'),
        ),
        if (note != null)
          Text(
            l10n.energyRestingNote(note),
            style: TokenText.caption.copyWith(
              color: warning
                  ? TokenColors.statusWarning
                  : TokenColors.textMuted,
            ),
          ),
      ],
    );
  }
}

/// The smoothed balance in words, opening its working.
class _SmoothedLine extends StatelessWidget {
  const _SmoothedLine({
    required this.smoothed,
    required this.date,
    required this.holding,
  });

  final num smoothed;
  final DateTime date;
  final bool holding;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Semantics(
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
                  switch (smoothed) {
                    final b when holding && b.round() == 0 =>
                      l10n.smoothedLevelLine,
                    final b when holding => l10n.smoothedDeficitLine(
                      levelInWords(l10n, b),
                    ),
                    final b => l10n.smoothedDeficitLine(
                      balanceInWords(l10n, b),
                    ),
                  },
                  style: TokenText.bodyS.copyWith(color: TokenColors.textMuted),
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
    );
  }
}
