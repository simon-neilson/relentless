import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:go_router/go_router.dart';
import 'package:lucide_icons_flutter/lucide_icons.dart';
import 'package:material_ui/material_ui.dart';

import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';
import '../../routing/app_routes.dart';
import '../../theme/tokens.g.dart';
import 'beat_last_time.dart';
import 'effort.dart';
import 'exercise_note.dart';
import 'live_session.dart';
import 'quantity_controls.dart';
import 'set_flow.dart';
import 'plates_sheet.dart';
import 'set_quantities.dart';
import 'stepper_field.dart';
import 'train_format.dart';
import 'unit_sheet.dart';
import 'weight_rules.dart';
import 'weight_units.dart';

/// The current exercise: every set beside last week's, the current one
/// expanded with steppers (FR-TRN-08).
class LiveExerciseCard extends ConsumerWidget {
  const LiveExerciseCard({
    super.key,
    required this.state,
    required this.exercise,
    required this.onTimerFinish,
    this.onTick,
  });

  final LiveSessionState state;
  final ExerciseView exercise;
  final VoidCallback onTimerFinish;

  /// Logs a set from its row's tick (FR-TRN-08); the screen says how it
  /// went and starts its rest.
  final void Function(int setNo)? onTick;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final rule = WeightRule.parse(exercise.weightRule?.value);
    final current = state.currentSetNo;
    final sets = exercise.sets ?? const <SetView>[];
    final previous = controller.stepTarget(-1);
    final next = controller.stepTarget(1);
    final muted = TokenText.caption.copyWith(
      fontSize: 12,
      color: TokenColors.textMuted,
    );
    // Rest is per set now (FR-TRN-27), so it sits on the current set. Rep
    // ranges and volume are for exercises that record them (FR-TRN-40).
    final quantities = quantitiesOf(exercise);
    final weights = isWeightAndReps(quantities);
    final subtitle = [
      ...?exercise.muscles,
      if (quantities.contains(SetQuantity.reps))
        l10n.trainRepRange(exercise.repMin ?? 0, exercise.repMax ?? 0),
    ].join(' · ');
    return Container(
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: TokenColors.surfaceGlass,
        borderRadius: BorderRadius.circular(20),
        border: Border.all(color: TokenColors.borderGlass),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Expanded(
                // The name opens the exercise's page (FR-TRN-47).
                child: InkWell(
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                  onTap: exercise.exerciseId == null
                      ? null
                      : () => context.push(
                          AppRoutes.trainExercise(exercise.exerciseId!),
                        ),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        exercise.name ?? '',
                        style: TokenText.title.copyWith(fontSize: 16),
                      ),
                      const SizedBox(height: 2),
                      // The pin that adds a note sits at the end of this
                      // line, so the name keeps its width (FR-TRN-08).
                      Row(
                        children: [
                          if (subtitle.isNotEmpty)
                            Flexible(child: Text(subtitle, style: muted)),
                          AddExerciseNoteButton(exercise: exercise),
                        ],
                      ),
                    ],
                  ),
                ),
              ),
              if (weights)
                Column(
                  crossAxisAlignment: CrossAxisAlignment.end,
                  children: [
                    Text.rich(
                      TextSpan(
                        text: WeightFormat.volume(
                          exercise.volume,
                          unitOf(exercise),
                        ),
                        style: TokenText.bodyS.copyWith(
                          fontWeight: FontWeight.w600,
                          fontSize: 13,
                        ),
                        children: [
                          if (exercise.previousVolume != null)
                            TextSpan(
                              text:
                                  ' / ${WeightFormat.volume(exercise.previousVolume, unitOf(exercise))}',
                              style: const TextStyle(
                                fontWeight: FontWeight.w400,
                                color: TokenColors.textMuted,
                              ),
                            ),
                        ],
                      ),
                    ),
                    if (exercise.pace?.percent != null)
                      Text(
                        l10n.trainSameSets(
                          TrainFormat.percent(exercise.pace!.percent),
                        ),
                        style: TokenText.caption.copyWith(
                          fontSize: 11,
                          fontWeight: FontWeight.w700,
                          color: TokenColors.accentLight,
                        ),
                      ),
                  ],
                ),
            ],
          ),
          if ((exercise.notes?.trim() ?? '').isNotEmpty) ...[
            const SizedBox(height: 8),
            ExerciseNote(exercise: exercise),
          ],
          const SizedBox(height: 6),
          ExcludeSemantics(
            child: Padding(
              padding: const EdgeInsets.symmetric(horizontal: 8),
              child: Row(
                children: [
                  SizedBox(
                    width: 26,
                    child: Text(
                      l10n.trainColumnSet.toUpperCase(),
                      style: _columnStyle,
                    ),
                  ),
                  SizedBox(
                    width: 92,
                    child: Text(
                      l10n.trainColumnLastWeek.toUpperCase(),
                      style: _columnStyle,
                    ),
                  ),
                  Expanded(
                    child: Text(
                      l10n.trainColumnToday.toUpperCase(),
                      style: _columnStyle,
                    ),
                  ),
                  SizedBox(
                    width: 50,
                    child: Text(
                      l10n
                          .trainColumnChange(unitOf(exercise).symbol(l10n))
                          .toUpperCase(),
                      textAlign: TextAlign.right,
                      style: _columnStyle,
                    ),
                  ),
                  const SizedBox(width: _tickWidth),
                ],
              ),
            ),
          ),
          const SizedBox(height: 4),
          for (final s in sets) ...[
            if (s.setNo == current)
              _CurrentSet(
                state: state,
                exercise: exercise,
                set: s,
                rule: rule,
                onTimerFinish: onTimerFinish,
              )
            else
              _SetRow(
                exercise: exercise,
                set: s,
                onTap: () => controller.selectSet(s.setNo!),
                onTick: onTick == null || !controller.canTick(exercise, s)
                    ? null
                    : () => onTick!(s.setNo!),
              ),
            const SizedBox(height: 6),
          ],
          Row(
            mainAxisAlignment: MainAxisAlignment.spaceBetween,
            children: [
              _PillButton(
                key: const ValueKey('trainPreviousSet'),
                icon: LucideIcons.chevronLeft,
                label: _stepLabel(l10n, previous, l10n.trainPrevious),
                onTap: previous == null
                    ? null
                    : () => controller.goTo(previous),
              ),
              TextButton.icon(
                icon: const Icon(LucideIcons.plus, size: 14),
                label: Text(l10n.trainAddSet),
                onPressed: sets.length >= 12 ? null : controller.addSet,
              ),
              _PillButton(
                key: const ValueKey('trainNextSet'),
                trailing: true,
                icon: LucideIcons.chevronRight,
                label: _stepLabel(l10n, next, l10n.trainNext),
                onTap: next == null ? null : () => controller.goTo(next),
              ),
            ],
          ),
        ],
      ),
    );
  }

  /// "Set 3" within the exercise; "Previous" or "Next" into another one.
  String _stepLabel(AppLocalizations l10n, SetPlace? to, String other) =>
      to != null && to.exercise == state.exerciseIndex
      ? l10n.trainSetN(to.setNo)
      : other;

  static const _tickWidth = 44.0;

  static final _columnStyle = TokenText.label.copyWith(
    fontSize: 10.5,
    color: TokenColors.textMuted,
  );
}

class _SetRow extends ConsumerWidget {
  const _SetRow({
    required this.exercise,
    required this.set,
    required this.onTap,
    this.onTick,
  });

  final ExerciseView exercise;
  final SetView set;
  final VoidCallback onTap;

  /// Logs this set as its row shows it; null when it can't be (FR-TRN-08).
  final VoidCallback? onTick;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scale = ref.watch(effortScaleProvider);
    final l10n = AppLocalizations.of(context);
    final done = set.done == true;
    final warm = set.kind?.value == 'WARMUP';
    final last = set.last;
    final suggestion = set.suggestion;
    final today = done
        ? Effort.withFigures(
            l10n,
            scale,
            figuresOf(l10n, exercise, set.toJson()),
            set.rpe,
          )
        : suggestion?.load == null
        ? '–'
        : TrainFormat.set(
            suggestion!.amount ?? unitOf(exercise).fromKg(suggestion.load!),
            suggestion.reps,
          );
    return Semantics(
      button: true,
      label: done
          ? l10n.trainSetDoneSemantics(
              set.setNo ?? 0,
              today,
              last == null ? '' : figuresOf(l10n, exercise, last.toJson()),
            )
          : l10n.trainSetToDoSemantics(set.setNo ?? 0, today),
      // The tick is a button of its own, so only the figures are left out.
      container: true,
      child: InkWell(
        borderRadius: BorderRadius.circular(10),
        onTap: onTap,
        child: Container(
          height: TokenLayout.minTouchTarget,
          padding: const EdgeInsets.symmetric(horizontal: 8),
          decoration: BoxDecoration(
            borderRadius: BorderRadius.circular(10),
            // Completed sets fill with the brand gradient (FR-TRN-08), kept faint.
            gradient: done
                ? LinearGradient(
                    colors: [
                      for (final c in TokenGradients.brandColors)
                        c.withValues(alpha: 0.16),
                    ],
                    stops: TokenGradients.brandStops,
                  )
                : null,
            color: done ? null : TokenColors.surfaceFaint,
          ),
          child: Row(
            children: [
              Expanded(
                child: ExcludeSemantics(
                  child: Row(
                    children: [
                      SizedBox(
                        width: 26,
                        child: Text(
                          '${set.setNo}',
                          style: TokenText.bodyS.copyWith(
                            fontSize: 13,
                            fontWeight: FontWeight.w700,
                            color: done
                                ? TokenColors.accentLight
                                : TokenColors.textMuted,
                          ),
                        ),
                      ),
                      SizedBox(
                        width: 92,
                        child: Text(
                          last == null
                              ? '–'
                              : figuresOf(l10n, exercise, last.toJson()),
                          style: TokenText.bodyS.copyWith(
                            fontSize: 13,
                            color: TokenColors.textMuted,
                          ),
                        ),
                      ),
                      Expanded(
                        child: _Today(
                          today,
                          done: done,
                          warm: warm,
                          target: suggestion?.load != null,
                        ),
                      ),
                      SizedBox(
                        width: 50,
                        child: _VolumeChange(
                          set.volumeChange,
                          unitOf(exercise),
                        ),
                      ),
                    ],
                  ),
                ),
              ),
              _Tick(
                done: done,
                label: l10n.trainTickSet(set.setNo ?? 0, today),
                onTap: onTick,
              ),
            ],
          ),
        ),
      ),
    );
  }
}

/// A set's figures today: as logged, or its target, in its own colour so
/// it's never taken for a logged set.
class _Today extends StatelessWidget {
  const _Today(
    this.figures, {
    required this.done,
    required this.warm,
    required this.target,
  });

  final String figures;
  final bool done;
  final bool warm;

  /// It has a suggested target.
  final bool target;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Text.rich(
      TextSpan(
        text: figures,
        style: TokenText.bodyS.copyWith(
          fontWeight: done ? FontWeight.w600 : FontWeight.w400,
          color: done
              ? TokenColors.textPrimary
              : !target
              ? TokenColors.textMuted
              : TokenColors.textTarget,
        ),
        children: [
          if (warm)
            TextSpan(
              text: '  ${l10n.trainWarmUp}',
              style: const TextStyle(fontSize: 11),
            ),
          if (!done && target)
            TextSpan(
              text: '  ${l10n.trainSuggested}',
              style: const TextStyle(fontSize: 11),
            ),
        ],
      ),
    );
  }
}

/// A logged set's volume against the same set last time.
class _VolumeChange extends StatelessWidget {
  const _VolumeChange(this.change, this.unit);

  final num? change;

  /// The exercise's unit; the change comes in kg.
  final WeightUnit unit;

  @override
  Widget build(BuildContext context) => Text(
    change == null ? '' : WeightFormat.volumeChange(change!, unit),
    textAlign: TextAlign.right,
    style: TokenText.caption.copyWith(
      fontSize: 12,
      fontWeight: FontWeight.w700,
      color: (change ?? 0) >= 0
          ? TokenColors.accentLight
          : TokenColors.statusWarning,
    ),
  );
}

class _CurrentSet extends ConsumerWidget {
  const _CurrentSet({
    required this.state,
    required this.exercise,
    required this.set,
    required this.rule,
    required this.onTimerFinish,
  });

  final LiveSessionState state;
  final ExerciseView exercise;
  final SetView set;
  final WeightRule rule;
  final VoidCallback onTimerFinish;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    // The weight, its step and fixed base are in the exercise's unit
    // (FR-TRN-49); bodyweight comes in kg.
    final weightUnit = unitOf(exercise);
    final symbol = weightUnit.symbol(l10n);
    final load = state.draftLoad;
    final bodyweight = _bodyweight();
    final counted = load == null
        ? null
        : rule.counted(
            load,
            bodyweight: bodyweight == null
                ? null
                : weightUnit.fromKg(bodyweight),
            base: exercise.baseLoad,
          );
    final unit = rule.countsDifferently && counted != null
        ? l10n.trainCounts(
            rule.unit(l10n, symbol),
            WeightFormat.load(weightUnit.toKg(counted), weightUnit),
            symbol,
          )
        : rule.unit(l10n, symbol);
    // What the exercise's sets record (FR-TRN-40): weight and reps get the
    // steppers, anything else its own control.
    final quantities = quantitiesOf(exercise);
    final weight = quantities.contains(SetQuantity.weight);
    final reps = quantities.contains(SetQuantity.reps);
    final suggested = !state.touched && set.done != true;
    return Container(
      padding: const EdgeInsets.all(8),
      decoration: BoxDecoration(
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: TokenColors.selectedBorder),
        color: TokenColors.selectedFill,
      ),
      child: Column(
        children: [
          _CurrentSetHeading(exercise: exercise, set: set),
          if (weight || reps) const SizedBox(height: 8),
          if (weight || reps)
            _Steppers(
              state: state,
              step: TrainFormat.load(exercise.weightStep),
              symbol: symbol,
              unit: unit,
              weight: weight,
              reps: reps,
              suggested: suggested,
            ),

          QuantityControls(
            // A fresh timer for each set.
            key: ValueKey(('timer', exercise.id, set.setNo)),
            quantities: quantities,
            seconds: state.draftSeconds,
            meters: state.draftMeters,
            count: state.draftCount,
            value: state.draftValue,
            unit: exercise.unit,
            targetSeconds: exercise.targetSeconds,
            suggested: suggested,
            onSeconds: controller.setSeconds,
            onMeters: controller.setMeters,
            onCount: controller.setCount,
            onValue: controller.setValue,
            timerWords: (
              title: exercise.name ?? l10n.trainTime,
              body: l10n.trainSetN(set.setNo ?? 1),
              pause: l10n.trainTimerPauseShort,
              resume: l10n.trainTimerResume,
              finish: l10n.trainTimerFinish,
              timeUp: l10n.trainTimerTimeUp,
            ),
            onTimerFinish: onTimerFinish,
          ),
          if (BeatLastTime.forSet(
                exercise: exercise,
                set: set,
                counted: counted == null ? null : weightUnit.toKg(counted),
                kind: state.draftKind,
              )
              case final beat?)
            _BeatLastTimeHint(beat: beat, unit: weightUnit),
          const SizedBox(height: 6),
          // Warm-up and drop sets are for weights; effort is for any set,
          // and stays out of the way until tapped (FR-TRN-12).
          _KindChips(
            kinds: isWeightAndReps(quantities),
            selected: state.draftKind,
            onSelected: controller.setKind,
            rpe: state.draftRpe,
            onRpe: controller.setRpe,
            // The unit the exercise's weights are in (FR-TRN-49).
            unitChip: weight && exercise.exerciseId != null
                ? WeightUnitChip(
                    exerciseId: exercise.exerciseId!,
                    exerciseName: exercise.name ?? '',
                    unit: weightUnit,
                    onChanged: controller.reloadForUnit,
                  )
                : null,
          ),
          _RestAfter(
            seconds: state.draftRest ?? exercise.restSeconds ?? 90,
            off: state.draftRestOff,
          ),
          // A set already logged: Save set in the dock puts changes right,
          // and Do again adds another like it (FR-TRN-12).
          if (set.done == true)
            Align(
              alignment: Alignment.centerRight,
              child: TextButton.icon(
                key: const ValueKey('trainDoAgain'),
                icon: const Icon(LucideIcons.repeat, size: 14),
                label: Text(l10n.trainDoAgain),
                onPressed: (exercise.sets?.length ?? 0) >= 12
                    ? null
                    : controller.repeatSet,
              ),
            ),
        ],
      ),
    );
  }

  num? _bodyweight() {
    for (final e in state.workout?.exercises ?? const <ExerciseView>[]) {
      for (final s in e.sets ?? const <SetView>[]) {
        if (s.bodyweightUsed != null) return s.bodyweightUsed;
      }
    }
    return null;
  }
}

/// The open set's number, last week's figures and the target.
class _CurrentSetHeading extends StatelessWidget {
  const _CurrentSetHeading({required this.exercise, required this.set});

  final ExerciseView exercise;
  final SetView set;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final last = set.last;
    final suggestion = set.suggestion;
    return Row(
      children: [
        SizedBox(
          width: 26,
          child: Text(
            '${set.setNo}',
            style: TokenText.bodyS.copyWith(
              fontSize: 13,
              fontWeight: FontWeight.w700,
            ),
          ),
        ),
        SizedBox(
          width: 92,
          child: Text(
            last == null ? '–' : figuresOf(l10n, exercise, last.toJson()),
            style: TokenText.bodyS.copyWith(
              fontSize: 13,
              color: TokenColors.textMuted,
            ),
          ),
        ),
        Expanded(
          child: Text(
            suggestion?.load == null
                ? l10n.trainNow
                : l10n.trainNowSuggested(
                    TrainFormat.set(
                      suggestion!.amount ??
                          unitOf(exercise).fromKg(suggestion.load!),
                      suggestion.reps,
                    ),
                  ),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: TokenText.caption.copyWith(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: suggestion?.load == null
                  ? TokenColors.accentLight
                  : TokenColors.textTarget,
            ),
          ),
        ),
      ],
    );
  }
}

/// The weight and reps steppers, starting at the suggestion.
class _Steppers extends ConsumerWidget {
  const _Steppers({
    required this.state,
    required this.step,
    required this.symbol,
    required this.unit,
    required this.weight,
    required this.reps,
    required this.suggested,
  });

  final LiveSessionState state;

  /// The weight step, as shown.
  final String step;

  /// The weight's unit alone: "kg" or "lb".
  final String symbol;

  /// The weight's unit, with what it counts as when that differs.
  final String unit;
  final bool weight;
  final bool reps;
  final bool suggested;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final load = state.draftLoad;
    final exercise = state.exercise;
    return Row(
      children: [
        if (weight)
          Expanded(
            child: StepperField(
              value: TrainFormat.load(load),
              unit: unit,
              suggested: suggested,
              semanticsLabel: l10n.trainWeight,
              decreaseLabel: l10n.trainDecreaseWeight(step, symbol),
              increaseLabel: l10n.trainIncreaseWeight(step, symbol),
              onStep: controller.stepLoad,
              onTyped: controller.setLoad,
              onTapValue: exercise != null && loadsPlates(exercise)
                  ? () => showPlatesSheet(context, ref, exercise)
                  : null,
            ),
          ),
        if (weight && reps) const SizedBox(width: 8),
        if (reps)
          Expanded(
            child: StepperField(
              value: '${state.draftReps ?? '–'}',
              unit: l10n.trainReps,
              decimal: false,
              suggested: suggested,
              semanticsLabel: l10n.trainReps,
              decreaseLabel: l10n.trainDecreaseReps,
              increaseLabel: l10n.trainIncreaseReps,
              onStep: controller.stepReps,
              onTyped: (n) => controller.setReps(n.round()),
            ),
          ),
      ],
    );
  }
}

/// Working set, warm-up or drop set, when [kinds], the set's effort, and
/// the weight's unit.
class _KindChips extends StatelessWidget {
  const _KindChips({
    required this.kinds,
    required this.selected,
    required this.onSelected,
    required this.rpe,
    required this.onRpe,
    this.unitChip,
  });

  final bool kinds;
  final String selected;
  final void Function(String kind) onSelected;
  final num? rpe;
  final ValueChanged<num?> onRpe;

  /// The weight unit's chip, last in the row.
  final Widget? unitChip;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    return Align(
      alignment: Alignment.centerLeft,
      child: Wrap(
        spacing: 6,
        runSpacing: 4,
        children: [
          if (kinds)
            for (final (kind, label) in [
              ('WORKING', l10n.trainWorkingSet),
              ('WARMUP', l10n.trainWarmUp),
              ('DROP', l10n.trainDropSet),
            ])
              ChoiceChip(
                label: Text(label),
                selected: selected == kind,
                onSelected: (_) => onSelected(kind),
                // The fill says which is chosen; no tick, so the effort
                // chip fits on the same line.
                showCheckmark: false,
                labelPadding: const EdgeInsets.symmetric(horizontal: 2),
                visualDensity: VisualDensity.compact,
              ),
          EffortChip(rpe: rpe, onChanged: onRpe),
          ?unitChip,
        ],
      ),
    );
  }
}

/// On the last set to do, the reps at this weight that take the exercise
/// past last time's volume (FR-TRN-30). It follows the weight steppers.
class _BeatLastTimeHint extends StatelessWidget {
  const _BeatLastTimeHint({required this.beat, required this.unit});

  final BeatLastTime beat;

  /// The exercise's unit; volumes come in kg.
  final WeightUnit unit;

  @override
  Widget build(BuildContext context) {
    final l10n = AppLocalizations.of(context);
    final text = switch (beat) {
      BeatWith(:final reps, :final previous) => l10n.trainBeatLastTimeReps(
        reps,
        WeightFormat.volume(previous, unit),
        unit.symbol(l10n),
      ),
      BeatAlready(:final previous) => l10n.trainBeatLastTimeDone(
        WeightFormat.volume(previous, unit),
        unit.symbol(l10n),
      ),
    };
    return Padding(
      padding: const EdgeInsets.only(top: 8),
      child: Semantics(
        liveRegion: true,
        child: Row(
          children: [
            const Icon(
              LucideIcons.trophy,
              size: 14,
              color: TokenColors.accentLight,
            ),
            const SizedBox(width: 6),
            Expanded(
              child: Text(
                text,
                style: TokenText.caption.copyWith(
                  fontSize: 12,
                  fontWeight: FontWeight.w700,
                  color: TokenColors.accentLight,
                ),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

/// The rest after the current set, ±15 s (FR-TRN-27), with its Rest tick
/// (FR-TRN-10): off, no timer runs after the set, and the length is kept
/// for when it's back on.
class _RestAfter extends ConsumerWidget {
  const _RestAfter({required this.seconds, required this.off});

  final int seconds;
  final bool off;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final l10n = AppLocalizations.of(context);
    final controller = ref.read(liveSessionProvider.notifier);
    final time = TrainFormat.clock(Duration(seconds: seconds));
    return Row(
      children: [
        Expanded(
          child: MergeSemantics(
            child: InkWell(
              key: const ValueKey('trainRestTick'),
              borderRadius: BorderRadius.circular(TokenRadius.chip),
              onTap: () => controller.setRestOff(!off),
              child: Row(
                children: [
                  Checkbox(
                    value: !off,
                    visualDensity: VisualDensity.compact,
                    onChanged: (on) => controller.setRestOff(on != true),
                  ),
                  Flexible(
                    child: Text(
                      l10n.trainRestAfterSet,
                      style: TokenText.caption.copyWith(
                        fontSize: 12,
                        color: TokenColors.textMuted,
                      ),
                    ),
                  ),
                ],
              ),
            ),
          ),
        ),
        IconButton(
          tooltip: l10n.trainLessRest,
          icon: const Icon(LucideIcons.minus, size: 16),
          onPressed: off || seconds <= 0 ? null : () => controller.stepRest(-1),
        ),
        Semantics(
          label: '${l10n.trainRestAfterSet} $time',
          excludeSemantics: true,
          child: Text(
            time,
            style: TokenText.bodyS.copyWith(
              fontSize: 14,
              fontWeight: FontWeight.w600,
              color: off ? TokenColors.textMuted : null,
            ),
          ),
        ),
        IconButton(
          tooltip: l10n.trainMoreRest,
          icon: const Icon(LucideIcons.plus, size: 16),
          onPressed: off || seconds >= LiveSessionController.maxRest
              ? null
              : () => controller.stepRest(1),
        ),
      ],
    );
  }
}

class _PillButton extends StatelessWidget {
  const _PillButton({
    super.key,
    required this.icon,
    required this.label,
    required this.onTap,
    this.trailing = false,
  });

  final IconData icon;
  final String label;
  final VoidCallback? onTap;
  final bool trailing;

  @override
  Widget build(BuildContext context) {
    final children = [
      Icon(icon, size: 14),
      const SizedBox(width: 4),
      Text(
        label,
        style: TokenText.bodyS.copyWith(
          fontSize: 13,
          fontWeight: FontWeight.w600,
        ),
      ),
    ];
    return Opacity(
      opacity: onTap == null ? 0.4 : 1,
      child: Material(
        color: TokenColors.surfaceInset,
        shape: const StadiumBorder(),
        child: InkWell(
          customBorder: const StadiumBorder(),
          onTap: onTap,
          child: Container(
            height: TokenLayout.minTouchTarget,
            padding: const EdgeInsets.symmetric(horizontal: 12),
            child: Row(
              mainAxisSize: MainAxisSize.min,
              children: trailing ? children.reversed.toList() : children,
            ),
          ),
        ),
      ),
    );
  }
}

/// The tick at the end of a set row (FR-TRN-08): filled once the set is
/// logged; on a set still to do, one tap logs it as shown. Rows that can't
/// be logged that way keep the space, so the columns line up.
class _Tick extends StatelessWidget {
  const _Tick({required this.done, required this.label, required this.onTap});

  final bool done;
  final String label;
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    const size = 30.0;
    if (!done && onTap == null) {
      return const SizedBox(width: LiveExerciseCard._tickWidth);
    }
    final circle = Container(
      width: size,
      height: size,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: done ? TokenColors.accentLight : null,
        border: done
            ? null
            : Border.all(
                color: TokenColors.accentLight.withValues(alpha: 0.55),
                width: 2,
              ),
      ),
      child: Icon(
        LucideIcons.check,
        size: 16,
        color: done ? TokenColors.textOnGradient : TokenColors.accentLight,
      ),
    );
    if (done) {
      return ExcludeSemantics(
        child: SizedBox(
          width: LiveExerciseCard._tickWidth,
          child: Center(child: circle),
        ),
      );
    }
    return Semantics(
      button: true,
      label: label,
      excludeSemantics: true,
      child: InkResponse(
        key: const ValueKey('trainTickSet'),
        onTap: onTap,
        radius: LiveExerciseCard._tickWidth / 2,
        child: SizedBox(
          width: LiveExerciseCard._tickWidth,
          height: TokenLayout.minTouchTarget,
          child: Center(child: circle),
        ),
      ),
    );
  }
}
