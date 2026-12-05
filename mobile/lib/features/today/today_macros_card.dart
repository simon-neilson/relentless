import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../../ui/glass_card.dart';
import '../../ui/macro_bar.dart';
import '../stats/stats_format.dart';

/// Protein, carbs and fat on Today against the targets derived for the day,
/// or defaults from the day's budget where none is set (FR-TRD-17), each bar
/// opening its figures in words.
class MacrosCard extends StatefulWidget {
  const MacrosCard({super.key, required this.day});

  final DayResponse day;

  @override
  State<MacrosCard> createState() => _MacrosCardState();
}

class _MacrosCardState extends State<MacrosCard> {
  /// Whether the protein breakdown (so far, target, to go) is open.
  bool _open = false;

  /// The macro's own target, or else a default from the day's budget
  /// (FR-TRD-17).
  TargetView? _aim(String metric) {
    TargetView? fallback;
    for (final target in widget.day.targets ?? const <TargetView>[]) {
      if (target.metric != metric) continue;
      if (target.byDefault != true) return target;
      fallback ??= target;
    }
    return fallback;
  }

  num? _target(String metric) => _aim(metric)?.value;

  bool _byDefault(String metric) => _aim(metric)?.byDefault == true;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final intake = widget.day.intake;
    final protein = intake?.proteinG;
    final proteinTarget = _target('intake.protein');
    final amount = StatsFormat.whole(protein ?? 0);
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
                  child: ExcludeSemantics(
                    child: _summary(l10n, protein, proteinTarget),
                  ),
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
          _chips(l10n, intake),
        ],
      ),
    );
  }

  Widget _summary(AppLocalizations l10n, num? protein, num? proteinTarget) =>
      Column(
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
                        text: ' ${_ofTarget(l10n, proteinTarget)}',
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

  Widget _chips(AppLocalizations l10n, DayResponseIntake? intake) => Row(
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
            byDefault: _byDefault(metric),
          ),
        ),
        if (metric != 'intake.fibre') const SizedBox(width: TokenSpace.s8),
      ],
    ],
  );

  String _ofTarget(AppLocalizations l10n, num target) =>
      _byDefault('intake.protein')
      ? l10n.ofDefaultTarget(StatsFormat.whole(target))
      : l10n.ofTarget(StatsFormat.whole(target));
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
  const _MacroChip({
    required this.label,
    this.value,
    this.target,
    this.byDefault = false,
  });

  final String label;
  final num? value;
  final num? target;

  /// The target is a default from the day's budget (FR-TRD-17).
  final bool byDefault;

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
              byDefault
                  ? l10n.ofDefaultTarget(StatsFormat.whole(target))
                  : l10n.ofTarget(StatsFormat.whole(target)),
              style: TokenText.caption.copyWith(color: TokenColors.textMuted),
            ),
        ],
      ),
    );
  }
}
