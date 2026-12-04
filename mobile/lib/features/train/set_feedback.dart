import '../../api/generated/relentless_api.dart';
import 'weight_units.dart';

/// How a set just logged compares with the same set last time (Simon,
/// 1 Dec 2026): its volume (counted load × reps) against last time's.
class SetFeedback {
  const SetFeedback({
    required this.setNo,
    required this.load,
    required this.reps,
    this.lastLoad,
    this.lastReps,
    this.change,
    this.percent,
    this.unit = WeightUnit.kg,
  });

  final int setNo;

  /// The weight in the exercise's [unit] (FR-TRN-49).
  final num? load;
  final int? reps;
  final WeightUnit unit;

  /// Last time's same set; null when there was none.
  final num? lastLoad;
  final int? lastReps;

  /// Volume against last time's, in kg and in %; null with nothing to
  /// compare.
  final num? change;
  final num? percent;

  bool get hasLast => lastReps != null;
  bool get up => (change ?? 0) >= 0;

  /// The feedback for set [setNo] of [exercise] once logged. Null for a set
  /// not done, or a warm-up, which doesn't count.
  static SetFeedback? of(ExerciseView exercise, int setNo) {
    final row = exercise.sets?.where((s) => s.setNo == setNo).firstOrNull;
    if (row == null || row.done != true || row.kind?.value == 'WARMUP') {
      return null;
    }
    final last = row.last;
    final today = (row.loadCounted ?? row.loadEntered ?? 0) * (row.reps ?? 0);
    final before = last == null
        ? null
        : (last.loadCounted ?? last.loadEntered ?? 0) * (last.reps ?? 0);
    final change = before == null ? null : today - before;
    final unit = unitOf(exercise);
    return SetFeedback(
      setNo: setNo,
      unit: unit,
      load: amountIn(row.toJson(), unit),
      reps: row.reps,
      lastLoad: last == null ? null : amountIn(last.toJson(), unit),
      lastReps: last?.reps,
      change: change,
      percent: before == null || before == 0
          ? null
          : ((change! / before) * 1000).round() / 10,
    );
  }

  /// A finished exercise's volume against last time's, in %: null until
  /// every set is done, or with no last time.
  static num? exercisePercent(ExerciseView exercise) {
    final sets = exercise.sets ?? const <SetView>[];
    if (sets.isEmpty || sets.any((s) => s.done != true)) return null;
    final before = exercise.previousVolume;
    if (before == null || before == 0) return null;
    return (((exercise.volume ?? 0) - before) / before * 1000).round() / 10;
  }
}
