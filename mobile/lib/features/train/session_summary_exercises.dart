part of 'session_summary_screen.dart';

// The summary's exercises: each one's line, its records and its sets.

/// A small icon beside a muted caption.
class _IconLine extends StatelessWidget {
  const _IconLine({
    required this.icon,
    required this.colour,
    required this.text,
    this.alignment = CrossAxisAlignment.start,
  });

  final IconData icon;
  final Color colour;
  final String text;

  /// Where the icon sits beside text that wraps.
  final CrossAxisAlignment alignment;

  @override
  Widget build(BuildContext context) => Row(
    crossAxisAlignment: alignment,
    children: [
      Icon(icon, size: 16, color: colour),
      const SizedBox(width: 8),
      Expanded(
        child: Text(
          text,
          style: TokenText.caption.copyWith(
            fontSize: 12,
            color: TokenColors.textMuted,
          ),
        ),
      ),
    ],
  );
}

/// An exercise's volume, and its change against last time.
class _ExerciseLine extends StatelessWidget {
  const _ExerciseLine(this.total, {required this.unit, this.onTap});

  final ExerciseTotal total;

  /// The exercise's unit; its volume comes in kg.
  final WeightUnit unit;

  /// Opens the exercise's page (FR-TRN-47).
  final VoidCallback? onTap;

  @override
  Widget build(BuildContext context) {
    final e = total;
    return Padding(
      padding: const EdgeInsets.only(top: 6),
      child: Row(
        children: [
          Expanded(
            child: InkWell(
              onTap: onTap,
              child: Text.rich(
                TextSpan(
                  text: e.name ?? '',
                  children: [
                    if (onTap != null)
                      const TextSpan(
                        text: ' ›',
                        style: TextStyle(color: TokenColors.accentLight),
                      ),
                  ],
                ),
                style: TokenText.bodyS.copyWith(fontSize: 13),
              ),
            ),
          ),
          Text.rich(
            TextSpan(
              text: WeightFormat.volume(e.volume, unit),
              style: TokenText.bodyS.copyWith(fontSize: 13),
              children: [
                if (e.percentChange case final change?)
                  TextSpan(
                    text: '  ${TrainFormat.percent(change)}',
                    style: TextStyle(
                      fontWeight: FontWeight.w700,
                      color: change >= 0
                          ? TokenColors.accentLight
                          : TokenColors.statusWarning,
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

/// A personal record, beside a trophy.
class _RecordLine extends StatelessWidget {
  const _RecordLine(this.text);

  final String text;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(top: 8),
    child: Row(
      children: [
        Container(
          width: 28,
          height: 28,
          decoration: const BoxDecoration(
            shape: BoxShape.circle,
            gradient: LinearGradient(
              begin: Alignment.topLeft,
              end: Alignment.bottomRight,
              colors: TokenGradients.brandColors,
              stops: TokenGradients.brandStops,
            ),
          ),
          child: const Icon(
            LucideIcons.trophy,
            size: 14,
            color: TokenColors.textOnGradient,
          ),
        ),
        const SizedBox(width: 10),
        Expanded(
          child: Text(
            text,
            style: TokenText.bodyS.copyWith(fontSize: 13, height: 1.35),
          ),
        ),
      ],
    ),
  );
}

/// A record in words: "Unilateral Bench Machine · 98.2 × 8 · most reps at 98.2 kg".
///
/// An exercise's record shows in its unit, the session's volume in
/// [gymUnit] (FR-TRN-49).
String recordText(
  AppLocalizations l10n,
  RecordView r,
  WorkoutView workout, [
  WeightUnit gymUnit = WeightUnit.kg,
]) {
  final name = r.exerciseName ?? workout.name ?? '';
  final unit = exerciseUnit(workout, r.exerciseId, gymUnit);
  final symbol = unit.symbol(l10n);
  final set = _setOf(r, workout, unit, l10n);
  return switch (r.kind?.value) {
    'HEAVIEST_LOAD' => l10n.trainRecordHeaviest(
      name,
      WeightFormat.load(r.value, unit),
      symbol,
    ),
    'BEST_E1RM' => l10n.trainRecordE1rm(
      name,
      set ?? '',
      WeightFormat.load(r.value, unit),
      symbol,
    ),
    'MOST_REPS_AT_LOAD' => l10n.trainRecordReps(
      name,
      TrainFormat.set(loadIn(r.atLoad, unit), r.value?.round()),
      WeightFormat.load(r.atLoad, unit),
      symbol,
    ),
    'EXERCISE_VOLUME' => l10n.trainRecordExerciseVolume(
      name,
      WeightFormat.volume(r.value, unit),
      symbol,
    ),
    _ => l10n.trainRecordSessionVolume(
      workout.name ?? '',
      WeightFormat.volume(r.value, gymUnit),
      gymUnit.symbol(l10n),
    ),
  };
}

/// The unit [exerciseId]'s weights are in, in [workout]; [fallback] when
/// it isn't there.
WeightUnit exerciseUnit(
  WorkoutView workout,
  String? exerciseId,
  WeightUnit fallback,
) {
  for (final e in workout.exercises ?? const <ExerciseView>[]) {
    if (e.exerciseId == exerciseId && exerciseId != null) {
      return WeightUnit.from(e.weightUnit) ?? fallback;
    }
  }
  return fallback;
}

String? _setOf(
  RecordView r,
  WorkoutView workout,
  WeightUnit unit,
  AppLocalizations l10n,
) {
  for (final e in workout.exercises ?? const <ExerciseView>[]) {
    for (final s in e.sets ?? const <SetView>[]) {
      if (s.id != null && s.id == r.setId) {
        final typed = typedOf(s.toJson());
        return TrainFormat.set(
          typed.amount,
          s.reps,
          unit: typed.unit == unit ? null : typed.unit.symbol(l10n),
        );
      }
    }
  }
  return null;
}

/// An exercise's done sets as pills ("98.2 × 8"), each opening the set to
/// fix it (FR-TRN-25). Warm-ups show muted.
class _SetPills extends ConsumerWidget {
  const _SetPills({required this.exercises, required this.onTap});

  final List<ExerciseView> exercises;
  final void Function(ExerciseView exercise, SetView set) onTap;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scale = ref.watch(effortScaleProvider);
    String figures(ExerciseView e, SetView set) => Effort.withFigures(
      AppLocalizations.of(context),
      scale,
      figuresOf(AppLocalizations.of(context), e, set.toJson()),
      set.rpe,
    );
    final l10n = AppLocalizations.of(context);
    final pills = [
      for (final e in exercises)
        for (final set in e.sets ?? const <SetView>[])
          if (set.done == true && set.id != null) (e, set),
    ];
    if (pills.isEmpty) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(top: 6, bottom: 2),
      child: Wrap(
        spacing: 6,
        runSpacing: 6,
        children: [
          for (final (e, set) in pills)
            Semantics(
              button: true,
              excludeSemantics: true,
              label: l10n.trainEditSetSemantics(
                set.setNo ?? 0,
                e.name ?? '',
                figures(e, set),
              ),
              child: Material(
                color: TokenColors.surfacePill,
                borderRadius: BorderRadius.circular(TokenRadius.chip),
                child: InkWell(
                  borderRadius: BorderRadius.circular(TokenRadius.chip),
                  onTap: () => onTap(e, set),
                  child: Padding(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 10,
                    ),
                    child: Text(
                      figures(e, set),
                      style: TokenText.caption.copyWith(
                        fontSize: 12,
                        fontFeatures: const [FontFeature.tabularFigures()],
                        color: set.kind?.value == 'WARMUP'
                            ? TokenColors.textMuted
                            : TokenColors.textPrimary,
                      ),
                    ),
                  ),
                ),
              ),
            ),
        ],
      ),
    );
  }
}

class _TargetBar extends StatelessWidget {
  const _TargetBar({required this.share});

  final double share;

  @override
  Widget build(BuildContext context) {
    final filled = share.clamp(0.0, 1.0);
    final tick = share <= 0 ? 1.0 : (1 / share).clamp(0.0, 1.0);
    return SizedBox(
      height: 18,
      child: LayoutBuilder(
        builder: (context, box) => Stack(
          alignment: Alignment.centerLeft,
          children: [
            Container(
              height: 10,
              decoration: BoxDecoration(
                color: TokenColors.surfaceTrack,
                borderRadius: BorderRadius.circular(5),
              ),
            ),
            Container(
              height: 10,
              width: box.maxWidth * filled,
              decoration: BoxDecoration(
                gradient: TokenGradients.brand,
                borderRadius: BorderRadius.circular(5),
              ),
            ),
            if (share > 1)
              Positioned(
                left: box.maxWidth * tick - 1,
                child: Container(
                  width: 2,
                  height: 18,
                  color: TokenColors.textOnGradient,
                ),
              ),
          ],
        ),
      ),
    );
  }
}
