part of 'live_exercise_card.dart';

// The set being done: its heading, steppers, kind chips and the hint to beat.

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
    final counted = _counted(weightUnit);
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
              unit: _unitLabel(l10n, weightUnit, counted),
              weight: weight,
              reps: reps,
              suggested: suggested,
            ),

          _quantityControls(l10n, controller, quantities, suggested),
          if (BeatLastTime.forSet(
                exercise: exercise,
                set: set,
                counted: counted == null ? null : weightUnit.toKg(counted),
                kind: state.draftKind,
              )
              case final beat?)
            _BeatLastTimeHint(beat: beat, unit: weightUnit),
          const SizedBox(height: 6),
          _kindChips(controller, quantities, weightUnit),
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

  /// The weight as the exercise's rule counts it, in the exercise's unit.
  num? _counted(WeightUnit weightUnit) {
    final load = state.draftLoad;
    final bodyweight = _bodyweight();
    return load == null
        ? null
        : rule.counted(
            load,
            bodyweight: bodyweight == null
                ? null
                : weightUnit.fromKg(bodyweight),
            base: exercise.baseLoad,
          );
  }

  /// The weight's unit, with what it counts as when the rule differs.
  String _unitLabel(
    AppLocalizations l10n,
    WeightUnit weightUnit,
    num? counted,
  ) {
    final symbol = weightUnit.symbol(l10n);
    return rule.countsDifferently && counted != null
        ? l10n.trainCounts(
            rule.unit(l10n, symbol),
            WeightFormat.load(weightUnit.toKg(counted), weightUnit),
            symbol,
          )
        : rule.unit(l10n, symbol);
  }

  /// Time, distance, count or a value, for sets that record them.
  Widget _quantityControls(
    AppLocalizations l10n,
    LiveSessionController controller,
    Set<SetQuantity> quantities,
    bool suggested,
  ) => QuantityControls(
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
  );

  /// Warm-up and drop sets are for weights; effort is for any set, and stays
  /// out of the way until tapped (FR-TRN-12).
  Widget _kindChips(
    LiveSessionController controller,
    Set<SetQuantity> quantities,
    WeightUnit weightUnit,
  ) => _KindChips(
    kinds: isWeightAndReps(quantities),
    selected: state.draftKind,
    onSelected: controller.setKind,
    rpe: state.draftRpe,
    onRpe: controller.setRpe,
    // The unit the exercise's weights are in (FR-TRN-49).
    unitChip:
        quantities.contains(SetQuantity.weight) && exercise.exerciseId != null
        ? WeightUnitChip(
            exerciseId: exercise.exerciseId!,
            exerciseName: exercise.name ?? '',
            unit: weightUnit,
            onChanged: controller.reloadForUnit,
          )
        : null,
  );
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
