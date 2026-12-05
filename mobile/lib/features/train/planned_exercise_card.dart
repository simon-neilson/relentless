import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../l10n/app_localizations.dart';
import '../../theme/tokens.g.dart';
import 'block_plan.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';

/// An exercise in the session being built: its name and a summary, opening
/// to its sets, reps, rest and targets (FR-TRN-04, FR-TRN-05).
class PlannedExerciseCard extends StatelessWidget {
  const PlannedExerciseCard({
    super.key,
    required this.index,
    required this.item,
    required this.expanded,
    required this.onTap,
    required this.onChanged,
    required this.onEdit,
    required this.onCopy,
  });

  final int index;
  final PlannedExercise item;
  final bool expanded;
  final VoidCallback onTap;
  final VoidCallback onChanged;

  /// Opens this exercise to change it everywhere it's used.
  final VoidCallback onEdit;

  /// Starts a new exercise as a copy of this one, and plans it here instead.
  final VoidCallback onCopy;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final rest = item.rest ?? item.defaultRest;
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Material(
        color: expanded ? TokenColors.selectedFill : TokenColors.surfaceGlass,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(TokenRadius.tile),
          side: BorderSide(
            color: expanded
                ? TokenColors.selectedBorder
                : TokenColors.borderGlass,
          ),
        ),
        child: Padding(
          padding: const EdgeInsets.fromLTRB(4, 4, 12, 8),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              Row(
                children: [
                  ReorderableDragStartListener(
                    index: index,
                    child: SizedBox.square(
                      dimension: TokenLayout.minTouchTarget,
                      child: Icon(
                        LucideIcons.gripVertical,
                        size: 18,
                        semanticLabel: l10n.trainDragToReorder,
                      ),
                    ),
                  ),
                  Expanded(
                    child: InkWell(
                      onTap: onTap,
                      child: Padding(
                        padding: const EdgeInsets.symmetric(vertical: 6),
                        child: Column(
                          crossAxisAlignment: CrossAxisAlignment.start,
                          children: [
                            Text(
                              item.name,
                              style: TokenText.bodyS.copyWith(
                                fontWeight: FontWeight.w600,
                              ),
                            ),
                            Text(
                              expanded
                                  ? l10n.trainCountsAs(
                                      item.rule.title(l10n).toLowerCase(),
                                    )
                                  : _summary(l10n, item, rest),
                              style: muted,
                            ),
                          ],
                        ),
                      ),
                    ),
                  ),
                ],
              ),
              if (expanded) ...[
                const SizedBox(height: 8),
                _Labelled(
                  label: item.weightAndReps
                      ? l10n.trainSetsRange
                      : l10n.trainRoundsRange,
                  child: StepperField(
                    value: '${item.sets}',
                    unit: l10n.trainSetsUnit,
                    decimal: false,
                    semanticsLabel: l10n.trainSets,
                    decreaseLabel: l10n.trainFewerSets,
                    increaseLabel: l10n.trainMoreSets,
                    onStep: (d) {
                      item.sets = (item.sets + d).clamp(1, item.maxSets);
                      onChanged();
                    },
                    onTyped: (n) {
                      item.sets = n.round().clamp(1, item.maxSets);
                      onChanged();
                    },
                  ),
                ),
                const SizedBox(height: 8),
                ..._targets(l10n, item, onChanged),
                if (item.records.contains(SetQuantity.reps))
                  Row(
                    children: [
                      Expanded(
                        child: _Labelled(
                          label: l10n.trainRepsFrom,
                          child: StepperField(
                            value: '${item.repMin}',
                            unit: l10n.trainReps,
                            decimal: false,
                            semanticsLabel: l10n.trainRepsFrom,
                            decreaseLabel: l10n.trainFewerReps,
                            increaseLabel: l10n.trainMoreReps,
                            onStep: (d) {
                              item.repMin = (item.repMin + d).clamp(
                                1,
                                item.repMax,
                              );
                              onChanged();
                            },
                            onTyped: (n) {
                              item.repMin = n.round().clamp(1, item.repMax);
                              onChanged();
                            },
                          ),
                        ),
                      ),
                      const SizedBox(width: 8),
                      Expanded(
                        child: _Labelled(
                          label: l10n.trainRepsTo,
                          child: StepperField(
                            value: '${item.repMax}',
                            unit: l10n.trainReps,
                            decimal: false,
                            semanticsLabel: l10n.trainRepsTo,
                            decreaseLabel: l10n.trainFewerReps,
                            increaseLabel: l10n.trainMoreReps,
                            onStep: (d) {
                              item.repMax = (item.repMax + d).clamp(
                                item.repMin,
                                100,
                              );
                              onChanged();
                            },
                            onTyped: (n) {
                              item.repMax = n.round().clamp(item.repMin, 100);
                              onChanged();
                            },
                          ),
                        ),
                      ),
                    ],
                  ),
                if (item.records.contains(SetQuantity.reps))
                  const SizedBox(height: 8),
                _Labelled(
                  label: l10n.trainRest,
                  child: StepperField(
                    value: '${rest}s',
                    unit: item.rest == null
                        ? l10n.trainRestDefault
                        : l10n.trainSeconds15,
                    decimal: false,
                    semanticsLabel: l10n.trainRest,
                    decreaseLabel: l10n.trainLessRest,
                    increaseLabel: l10n.trainMoreRest,
                    onStep: (d) {
                      item.rest = (rest + d * 15).clamp(0, 900);
                      onChanged();
                    },
                    onTyped: (n) {
                      item.rest = n.round().clamp(0, 900);
                      onChanged();
                    },
                  ),
                ),
                SwitchListTile(
                  contentPadding: const EdgeInsets.only(left: 8),
                  dense: true,
                  title: Text(l10n.trainRestAfterEachSet),
                  subtitle: Text(
                    item.superset
                        ? l10n.trainRestAfterSuperset
                        : l10n.trainRestAfterHint,
                    style: muted,
                  ),
                  // In a superset only the group's last exercise rests.
                  value: item.restAfter && !item.superset,
                  onChanged: item.superset
                      ? null
                      : (on) {
                          item.restAfter = on;
                          onChanged();
                        },
                ),
                Wrap(
                  spacing: 4,
                  children: [
                    TextButton.icon(
                      icon: const Icon(LucideIcons.pencil, size: 16),
                      label: Text(l10n.trainEditExercise),
                      onPressed: onEdit,
                    ),
                    TextButton.icon(
                      icon: const Icon(LucideIcons.copy, size: 16),
                      label: Text(l10n.trainCopyAsNew),
                      onPressed: onCopy,
                    ),
                  ],
                ),
              ],
            ],
          ),
        ),
      ),
    );
  }
}

/// "3 sets · 8–12 reps · rest 90 s", or for rounds of a time, a distance
/// or a count, "8 × 1:00 · rest 90 s".
String _summary(AppLocalizations l10n, PlannedExercise item, int rest) {
  if (item.records.contains(SetQuantity.reps)) {
    return l10n.trainItemSummary(item.sets, item.repMin, item.repMax, rest);
  }
  final each = [
    if (item.records.contains(SetQuantity.distance) &&
        item.targetMeters != null)
      TrainFormat.distance(item.targetMeters),
    if (item.records.contains(SetQuantity.time) && item.targetSeconds != null)
      TrainFormat.clock(Duration(seconds: item.targetSeconds!)),
    if (item.records.contains(SetQuantity.count) && item.targetCount != null)
      '${item.targetCount}',
  ];
  return each.isEmpty
      ? l10n.trainRoundsSummaryPlain(item.sets, rest)
      : l10n.trainRoundsSummary(item.sets, each.join(' · '), rest);
}

/// What each set aims for, for an exercise that records a time, a distance
/// or a count (FR-TRN-42). Left empty, the set runs as long as you go.
List<Widget> _targets(
  AppLocalizations l10n,
  PlannedExercise item,
  VoidCallback onChanged,
) => [
  if (item.records.contains(SetQuantity.time)) ...[
    _Labelled(
      label: l10n.trainEachTime,
      child: StepperField(
        value: item.targetSeconds == null
            ? '–'
            : TrainFormat.clock(Duration(seconds: item.targetSeconds!)),
        unit: l10n.trainSeconds15,
        decimal: false,
        semanticsLabel: l10n.trainEachTime,
        decreaseLabel: l10n.trainLessTime,
        increaseLabel: l10n.trainMoreTime,
        onStep: (d) {
          final now = item.targetSeconds ?? 60;
          item.targetSeconds = (item.targetSeconds == null ? now : now + d * 15)
              .clamp(15, 86400);
          onChanged();
        },
        onTyped: (n) {
          item.targetSeconds = n.round() <= 0
              ? null
              : n.round().clamp(1, 86400);
          onChanged();
        },
      ),
    ),
    const SizedBox(height: 8),
  ],
  if (item.records.contains(SetQuantity.distance)) ...[
    _Labelled(
      label: l10n.trainEachDistance,
      child: StepperField(
        value: item.targetMeters == null
            ? '–'
            : '${item.targetMeters!.round()}',
        unit: l10n.trainMetres,
        decimal: false,
        semanticsLabel: l10n.trainEachDistance,
        decreaseLabel: l10n.trainDecreaseDistance,
        increaseLabel: l10n.trainIncreaseDistance,
        onStep: (d) {
          final now = item.targetMeters ?? 400;
          item.targetMeters = (item.targetMeters == null ? now : now + d * 100)
              .clamp(100, 1000000);
          onChanged();
        },
        onTyped: (n) {
          item.targetMeters = n <= 0 ? null : n.clamp(1, 1000000);
          onChanged();
        },
      ),
    ),
    const SizedBox(height: 8),
  ],
  if (item.records.contains(SetQuantity.count)) ...[
    _Labelled(
      label: l10n.trainEachCount,
      child: StepperField(
        value: '${item.targetCount ?? '–'}',
        unit: l10n.trainCount,
        decimal: false,
        semanticsLabel: l10n.trainEachCount,
        decreaseLabel: l10n.trainDecreaseCount,
        increaseLabel: l10n.trainIncreaseCount,
        onStep: (d) {
          item.targetCount = ((item.targetCount ?? 0) + d).clamp(1, 100000);
          onChanged();
        },
        onTyped: (n) {
          item.targetCount = n.round() <= 0 ? null : n.round().clamp(1, 100000);
          onChanged();
        },
      ),
    ),
    const SizedBox(height: 8),
  ],
];

class _Labelled extends StatelessWidget {
  const _Labelled({required this.label, required this.child});

  final String label;
  final Widget child;

  @override
  Widget build(BuildContext context) {
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Padding(
          padding: const EdgeInsets.only(left: 4, bottom: 4),
          child: Text(
            label,
            style: TokenText.caption.copyWith(
              fontSize: 12,
              color: TokenColors.textMuted,
            ),
          ),
        ),
        child,
      ],
    );
  }
}
