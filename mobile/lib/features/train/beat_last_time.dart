import '../../api/generated/relentless_api.dart';

/// What the last set of an exercise needs to beat last time (FR-TRN-30).
///
/// "Last time" is the exercise's volume the last time it was done
/// (`previousVolume`, SPEC §5.6). Beating it means today's volume on the
/// exercise ends above it. The figure is the fewest whole reps at the weight
/// on the steppers that does that, given the sets already done today.
sealed class BeatLastTime {
  const BeatLastTime();

  /// The fewest reps for the last set to beat [previous]: worked out in
  /// hundredths of a kilo, so 4 × 68.2 against a gap of 272.8 needs 5, not 4.
  ///
  /// Null when there's nothing to say: no last time, the set isn't the only
  /// one left to do, it's a warm-up (which doesn't count), or the weight's
  /// counted load isn't known.
  static BeatLastTime? forSet({
    required ExerciseView exercise,
    required SetView set,
    required num? counted,
    required String kind,
  }) {
    final previous = exercise.previousVolume;
    if (previous == null || previous <= 0) return null;
    if (set.done == true || kind == 'WARMUP') return null;
    final sets = exercise.sets ?? const <SetView>[];
    final others = sets.where((s) => s.setNo != set.setNo);
    if (others.any((s) => s.done != true)) return null;
    final today = exercise.volume ?? 0;
    final gap = ((previous - today) * 100).round();
    if (gap < 0) return BeatAlready(previous);
    if (counted == null || counted <= 0) return null;
    final perRep = (counted * 100).round();
    if (perRep <= 0) return null;
    return BeatWith(gap ~/ perRep + 1, previous);
  }
}

/// [reps] at the current weight takes the exercise past [previous].
final class BeatWith extends BeatLastTime {
  const BeatWith(this.reps, this.previous);

  final int reps;
  final num previous;
}

/// Today's sets have already passed [previous], so any reps add to the lead.
final class BeatAlready extends BeatLastTime {
  const BeatAlready(this.previous);

  final num previous;
}
