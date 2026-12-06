import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import '../stats/stats_format.dart';
import 'energy_steps.dart';

/// The day's energy as steps to the balance (FR-TRD-01, DESIGN.md §6): one
/// row per part of the day on a shared axis, a surplus to the left and a
/// deficit to the right, then the balance with zero and the target marked.
/// Each row opens its Show the working through [onRow].
class EnergyStepsChart extends StatelessWidget {
  const EnergyStepsChart({
    super.key,
    required this.steps,
    required this.surplus,
    required this.holding,
    required this.onRow,
    required this.onBalance,
  });

  final EnergySteps steps;

  /// The balance is a surplus the person isn't aiming for: red, not blue.
  final bool surplus;

  /// Holding steady (NFR-UX-12): the ends read as over and under level, never
  /// as a surplus or a deficit.
  final bool holding;

  final void Function(EnergyStepKind kind) onRow;
  final VoidCallback? onBalance;

  /// Labels take this much of the row; the bars share the rest.
  static const double labelWidth = 116;
  static const double barHeight = 18;

  /// A surplus nobody aimed for: `status.error`, lightening as the brand
  /// gradient does.
  static final List<Color> surplusColors = [
    TokenColors.statusError,
    Color.lerp(TokenColors.statusError, TokenColors.textPrimary, 0.45)!,
  ];

  /// Eating is an entry in; the burn's parts are entries out, from the
  /// resting burn faintest to whatever else was burnt strongest.
  static Color colourOf(EnergyStepKind kind) => switch (kind) {
    EnergyStepKind.eaten => TokenColors.entryIn,
    EnergyStepKind.resting => TokenColors.entryOut.withValues(alpha: 0.45),
    EnergyStepKind.steps => TokenColors.entryOut.withValues(alpha: 0.65),
    EnergyStepKind.workouts ||
    EnergyStepKind.active => TokenColors.entryOut.withValues(alpha: 0.85),
    EnergyStepKind.other => TokenColors.entryOut,
  };

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final muted = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Padding(
          padding: const EdgeInsets.only(left: labelWidth),
          child: ExcludeSemantics(
            child: Row(
              mainAxisAlignment: MainAxisAlignment.spaceBetween,
              children: [
                Text(
                  holding ? l10n.energyAxisOver : l10n.energyAxisSurplus,
                  style: muted,
                ),
                Text(
                  holding ? l10n.energyAxisUnder : l10n.energyAxisDeficit,
                  style: muted,
                ),
              ],
            ),
          ),
        ),
        for (final row in steps.rows)
          _StepRow(
            label: _label(l10n, row.kind),
            kcal: row.kcal,
            onTap: () => onRow(row.kind),
            track: _Track(
              steps: steps,
              bars: [_Bar(row.from, row.to, colour: colourOf(row.kind))],
            ),
          ),
        if (steps.deficit case final deficit?)
          _StepRow(
            label: l10n.energyBalanceRow,
            onTap: onBalance,
            track: _Track(
              steps: steps,
              track: true,
              marks: true,
              bars: [
                _Bar(
                  0,
                  deficit,
                  gradient: surplus
                      ? surplusColors
                      : TokenGradients.brandColors,
                ),
              ],
            ),
          ),
      ],
    );
  }

  static String _label(AppLocalizations l10n, EnergyStepKind kind) =>
      switch (kind) {
        EnergyStepKind.eaten => l10n.eaten,
        EnergyStepKind.resting => l10n.estimatedBmrShort,
        EnergyStepKind.active => l10n.activeBurn,
        EnergyStepKind.steps => l10n.burnSteps,
        EnergyStepKind.workouts => l10n.burnWorkouts,
        EnergyStepKind.other => l10n.burnOther,
      };
}

/// A row: its name and figure, then its bar along the axis. The whole row is
/// the tap target.
class _StepRow extends StatelessWidget {
  const _StepRow({
    required this.label,
    required this.track,
    required this.onTap,
    this.kcal,
  });

  final String label;
  final double? kcal;
  final Widget track;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final figure = kcal == null ? null : StatsFormat.whole(kcal);
    return Semantics(
      button: onTap != null,
      label: figure == null ? label : l10n.energyStepSemantics(label, figure),
      excludeSemantics: true,
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(TokenRadius.chip),
        child: ConstrainedBox(
          constraints: const BoxConstraints(
            minHeight: TokenLayout.minTouchTarget,
          ),
          child: Row(
            children: [
              SizedBox(
                width: EnergyStepsChart.labelWidth,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    Text(
                      label,
                      style: TokenText.caption.copyWith(
                        color: TokenColors.textMuted,
                      ),
                    ),
                    if (figure != null)
                      Text.rich(
                        TextSpan(
                          text: figure,
                          children: [
                            TextSpan(
                              text: ' ${l10n.kcal}',
                              style: TokenText.caption.copyWith(
                                color: TokenColors.textMuted,
                              ),
                            ),
                          ],
                        ),
                        style: TokenText.bodyS.copyWith(
                          color: TokenColors.textPrimary,
                        ),
                      ),
                  ],
                ),
              ),
              Expanded(child: track),
            ],
          ),
        ),
      ),
    );
  }
}

/// One bar from [from] to [to] along the axis, in a colour or a gradient.
class _Bar {
  const _Bar(this.from, this.to, {this.colour, this.gradient});

  final double from;
  final double to;
  final Color? colour;
  final List<Color>? gradient;
}

/// The axis for one row: zero's line, the row's bars, and on the balance row
/// the track under it and the target's tick, with zero and the target named.
class _Track extends StatelessWidget {
  const _Track({
    required this.steps,
    required this.bars,
    this.track = false,
    this.marks = false,
  });

  final EnergySteps steps;
  final List<_Bar> bars;
  final bool track;
  final bool marks;

  @override
  Widget build(BuildContext context) {
    final reduceMotion = MediaQuery.of(context).disableAnimations;
    final duration = reduceMotion ? Duration.zero : TokenMotion.slow;
    final target = marks ? steps.target : null;
    final labels = TokenText.caption.copyWith(color: TokenColors.textMuted);
    return SizedBox(
      height: marks ? TokenLayout.minTouchTarget : EnergyStepsChart.barHeight,
      child: LayoutBuilder(
        builder: (context, box) {
          double x(double kcal) => box.maxWidth * steps.share(kcal);
          const top = 0.0;
          return Stack(
            clipBehavior: Clip.none,
            children: [
              if (track)
                Positioned(
                  left: 0,
                  right: 0,
                  top: top + 3,
                  height: EnergyStepsChart.barHeight - 6,
                  child: const DecoratedBox(
                    decoration: BoxDecoration(
                      color: TokenColors.surfaceTrack,
                      borderRadius: BorderRadius.all(Radius.circular(6)),
                    ),
                  ),
                ),
              for (final bar in bars)
                AnimatedPositioned(
                  duration: duration,
                  curve: TokenMotion.ease,
                  left: x(bar.from < bar.to ? bar.from : bar.to),
                  width: (x(bar.to) - x(bar.from)).abs(),
                  top: track ? top + 3 : top,
                  height: track
                      ? EnergyStepsChart.barHeight - 6
                      : EnergyStepsChart.barHeight,
                  child: DecoratedBox(
                    decoration: BoxDecoration(
                      color: bar.colour,
                      gradient: bar.gradient == null
                          ? null
                          : LinearGradient(
                              colors: bar.gradient!,
                              stops:
                                  identical(
                                    bar.gradient,
                                    TokenGradients.brandColors,
                                  )
                                  ? TokenGradients.brandStops
                                  : null,
                            ),
                      borderRadius: const BorderRadius.all(Radius.circular(5)),
                    ),
                  ),
                ),
              Positioned(
                left: x(0),
                top: top - 6,
                width: 1,
                height: EnergyStepsChart.barHeight + 12,
                child: ColoredBox(
                  color: TokenColors.textMuted.withValues(alpha: 0.6),
                ),
              ),
              if (target != null)
                Positioned(
                  left: (x(target) - 2).clamp(0, box.maxWidth - 4),
                  top: top - 4,
                  width: 4,
                  height: EnergyStepsChart.barHeight + 8,
                  child: const DecoratedBox(
                    decoration: BoxDecoration(
                      color: TokenColors.textTarget,
                      borderRadius: BorderRadius.all(Radius.circular(2)),
                    ),
                  ),
                ),
              if (marks) ...[
                Positioned(
                  left: x(0) - 4,
                  top: EnergyStepsChart.barHeight + 4,
                  child: Text('0', style: labels),
                ),
                if (target != null && target != 0)
                  Positioned(
                    left: (x(target) - 12).clamp(0, box.maxWidth - 32),
                    top: EnergyStepsChart.barHeight + 4,
                    child: Text(
                      StatsFormat.whole(target.abs()),
                      style: labels.copyWith(color: TokenColors.textTarget),
                    ),
                  ),
              ],
            ],
          );
        },
      ),
    );
  }
}
