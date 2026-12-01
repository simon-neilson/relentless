import '../../api/generated/relentless_api.dart';

/// A place in the session: an exercise, by its index, and one of its sets.
typedef SetPlace = ({int exercise, int setNo});

/// How the live session moves between sets and exercises (FR-TRN-08).
///
/// - After a set, the next set left in the exercise, counting on from the one
///   just done; then the next exercise with a set left, counting on from this
///   one and round to the start.
/// - In a superset (exercises linked with "superset with next"), the
///   exercises take turns: A1, B1, A2, B2.
/// - Previous and Next step through every set, done or not, crossing into the
///   exercise before or after.
abstract final class SetFlow {
  /// The first set still to do in [e].
  static int? firstPending(ExerciseView e) {
    for (final s in e.sets ?? const <SetView>[]) {
      if (s.done != true) return s.setNo;
    }
    return null;
  }

  /// The next set still to do in [e] after set [setNo], else the first.
  static int? pendingAfter(ExerciseView e, int setNo) {
    final sets = e.sets ?? const <SetView>[];
    for (final s in sets) {
      if (s.done != true && (s.setNo ?? 0) > setNo) return s.setNo;
    }
    return firstPending(e);
  }

  /// The first and last index of the superset [index] is in; itself alone
  /// when it isn't in one.
  static (int, int) superset(List<ExerciseView> exercises, int index) {
    var start = index;
    while (start > 0 && exercises[start - 1].supersetWithNext == true) {
      start--;
    }
    var end = index;
    while (end < exercises.length - 1 &&
        exercises[end].supersetWithNext == true) {
      end++;
    }
    return (start, end);
  }

  /// Where to go once set [setNo] of exercise [index] is logged, or null when
  /// every set is done.
  static SetPlace? afterLogging(
    List<ExerciseView> exercises,
    int index,
    int setNo,
  ) {
    if (exercises.isEmpty) return null;
    final (start, end) = superset(exercises, index);
    final size = end - start + 1;
    // In a superset, the next exercise in it with a set left, in turn.
    for (var k = 1; k < size; k++) {
      final i = start + (index - start + k) % size;
      final n = firstPending(exercises[i]);
      if (n != null) return (exercise: i, setNo: n);
    }
    final here = pendingAfter(exercises[index], setNo);
    if (here != null) return (exercise: index, setNo: here);
    return pendingFrom(exercises, end + 1);
  }

  /// The first set left in exercise [from] or any after it, round to the
  /// start; null when every set is done.
  static SetPlace? pendingFrom(List<ExerciseView> exercises, int from) {
    final count = exercises.length;
    for (var k = 0; k < count; k++) {
      final i = (from + k) % count;
      final n = firstPending(exercises[i]);
      if (n != null) return (exercise: i, setNo: n);
    }
    return null;
  }

  /// One set on ([by] 1) or back ([by] −1) from set [setNo] of exercise
  /// [index], across exercises; null at either end of the session. With no
  /// set open ([setNo] null), back opens the exercise's last set and on goes
  /// to the next exercise.
  static SetPlace? step(
    List<ExerciseView> exercises,
    int index,
    int? setNo,
    int by,
  ) {
    if (exercises.isEmpty) return null;
    final count = exercises[index].sets?.length ?? 0;
    final from = setNo ?? (by > 0 ? count : count + 1);
    final next = from + by;
    if (next >= 1 && next <= count) return (exercise: index, setNo: next);
    if (by > 0) {
      for (var i = index + 1; i < exercises.length; i++) {
        if ((exercises[i].sets ?? const []).isNotEmpty) {
          return (exercise: i, setNo: firstPending(exercises[i]) ?? 1);
        }
      }
    } else {
      for (var i = index - 1; i >= 0; i--) {
        final sets = exercises[i].sets ?? const <SetView>[];
        if (sets.isNotEmpty) return (exercise: i, setNo: sets.length);
      }
    }
    return null;
  }
}
