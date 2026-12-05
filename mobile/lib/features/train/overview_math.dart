import 'weight_rules.dart';
import 'weight_units.dart';

/// Applies a logged set to a session overview (the API's `WorkoutView` as
/// JSON) the way the server will, so the screen updates at once and keeps
/// working offline (NFR-UX-01, FR-TRN-15). The server's reply replaces it.
///
/// Volume, the set's change against last time, sets done and pace follow
/// SPEC §5.6. Suggestions for later sets wait for the server.
abstract final class OverviewMath {
  /// Marks set [setNo] of exercise entry [entryId] done. [entered] is the
  /// weight as typed, in [unit] (FR-TRN-49); the maths is in kg.
  static Map<String, Object?> logSet(
    Map<String, Object?> view, {
    required String entryId,
    required int setNo,
    required String setId,
    num? entered,
    WeightUnit unit = WeightUnit.kg,
    int? reps,
    int? seconds,
    num? meters,
    int? count,
    num? value,
    required String kind,
    num? rpe,
    num? bodyweight,
    int? rest,
    bool restOff = false,
    required DateTime at,
  }) {
    final copy = _deepCopy(view);
    final exercises = (copy['exercises'] as List).cast<Map<String, Object?>>();
    final exercise = exercises.firstWhere((e) => e['id'] == entryId);
    final rule = WeightRule.parse(exercise['weightRule'] as String?);
    // Only a set of weight and reps has a weight counted and a volume
    // (FR-TRN-40); other sets carry their own figures.
    final kg = entered == null ? null : unit.toKg(entered);
    // The exercise gives its fixed base in its own unit.
    final base = exercise['baseLoad'] as num?;
    final counted = kg == null
        ? null
        : rule.counted(
                kg,
                bodyweight: bodyweight,
                base: base == null
                    ? null
                    : (WeightUnit.from(exercise['weightUnit']) ?? WeightUnit.kg)
                          .toKg(base),
              ) ??
              kg.toDouble();
    final sets = (exercise['sets'] as List).cast<Map<String, Object?>>();
    var row = sets.where((s) => s['setNo'] == setNo).firstOrNull;
    if (row == null) {
      row = <String, Object?>{'setNo': setNo, 'notes': ''};
      sets.add(row);
      exercise['plannedSets'] = setNo;
    }
    final wasDone = row['done'] == true;
    final wasCounting = wasDone && row['kind'] != 'WARMUP';
    final oldVolume = wasCounting ? _volume(row) : 0;
    row
      ..['id'] = row['id'] ?? setId
      ..['done'] = true
      ..['kind'] = kind
      ..['loadEntered'] = kg
      ..['enteredAmount'] = entered
      ..['enteredUnit'] = entered == null ? null : unit.json
      ..['loadCounted'] = counted
      ..['bodyweightUsed'] = bodyweight
      ..['reps'] = reps
      ..['durationSeconds'] = seconds
      ..['distanceMeters'] = meters
      ..['count'] = count
      ..['value'] = value
      ..['rpe'] = rpe
      ..['restSeconds'] = rest ?? row['restSeconds'] ?? exercise['restSeconds']
      ..['restOff'] = restOff
      ..['completedAt'] = at.toUtc().toIso8601String();
    cascadeRests(exercise);
    final counts = kind != 'WARMUP';
    final weighted = counted != null && reps != null;
    final newVolume = counts && weighted ? counted * reps : 0;
    final last = row['last'] as Map<String, Object?>?;
    row['volumeChange'] =
        counts && weighted && last != null && last['loadCounted'] != null
        ? newVolume - _volume(last)
        : null;

    exercise['volume'] =
        (exercise['volume'] as num? ?? 0) - oldVolume + newVolume;
    // A set corrected into or out of a warm-up changes the sets counted.
    final change = counts && !wasCounting
        ? 1
        : !counts && wasCounting
        ? -1
        : 0;
    if (change != 0) {
      exercise['setsDone'] = (exercise['setsDone'] as int? ?? 0) + change;
      copy['setsDone'] = (copy['setsDone'] as int? ?? 0) + change;
    }
    exercise['pace'] = _pace([exercise]);
    copy['volume'] = (copy['volume'] as num? ?? 0) - oldVolume + newVolume;
    copy['pace'] = _pace(exercises);
    final previous = copy['previousVolume'] as num?;
    copy['beatPrevious'] =
        previous != null && (copy['volume'] as num) > previous;
    return copy;
  }

  /// A set's weight times its reps, or 0 for one without both.
  static num _volume(Map<String, Object?> set) {
    final load = set['loadCounted'] as num?;
    final reps = set['reps'] as int?;
    return load == null || reps == null ? 0 : load * reps;
  }

  /// Each set's rest (FR-TRN-27), as the server works it out: the rest
  /// recorded with a done set, else the rest after the set before it. Set 1
  /// takes the exercise's planned rest from the block.
  ///
  /// The Rest tick follows the same way (FR-TRN-10): as logged with a done
  /// set, else as the set before it; set 1 takes the exercise's default
  /// (`restAfter`, on when it has none).
  static void cascadeRests(Map<String, Object?> exercise) {
    var rest = exercise['restSeconds'] as int? ?? 90;
    var off = exercise['restAfter'] == false;
    final sets = (exercise['sets'] as List? ?? const [])
        .cast<Map<String, Object?>>();
    for (final s in sets) {
      if (s['done'] == true && s['restSeconds'] is int) {
        rest = s['restSeconds']! as int;
      } else {
        s['restSeconds'] = rest;
      }
      if (s['done'] == true) {
        off = s['restOff'] == true;
      } else {
        s['restOff'] = off;
      }
    }
  }

  /// The session finished on the phone at [endedAt], with a summary worked
  /// out here (FR-TRN-15): duration, sets, and volume against last time, by
  /// exercise too. Records and calories wait for the server.
  static Map<String, Object?> finish(
    Map<String, Object?> view, {
    required DateTime endedAt,
  }) {
    final copy = _deepCopy(view);
    final started = DateTime.tryParse(copy['startedAt'] as String? ?? '');
    final exercises = (copy['exercises'] as List? ?? const [])
        .cast<Map<String, Object?>>();
    final volume = copy['volume'] as num? ?? 0;
    final previous = copy['previousVolume'] as num?;
    double? percent(num now, num? before) => before == null || before == 0
        ? null
        : ((now - before) / before * 1000).round() / 10;
    copy
      ..['status'] = 'FINISHED'
      ..['endedAt'] = endedAt.toUtc().toIso8601String()
      ..['summary'] = {
        'durationMinutes': started == null
            ? 0
            : endedAt.difference(started).inMinutes,
        'sets': copy['setsDone'] as int? ?? 0,
        'percentChange': percent(volume, previous),
        'byExercise': [
          for (final e in exercises)
            {
              'exerciseId': e['exerciseId'],
              'name': e['name'],
              'volume': e['volume'] as num? ?? 0,
            },
        ],
        'records': const <Object?>[],
        'activeKcal': null,
        'blockComplete': false,
      };
    return copy;
  }

  static Map<String, Object?> _pace(List<Map<String, Object?>> exercises) {
    num today = 0;
    num last = 0;
    for (final exercise in exercises) {
      for (final row
          in (exercise['sets'] as List).cast<Map<String, Object?>>()) {
        final before = row['last'] as Map<String, Object?>?;
        if (row['done'] != true || row['kind'] == 'WARMUP' || before == null) {
          continue;
        }
        today += (row['loadCounted'] as num) * (row['reps'] as int);
        last += (before['loadCounted'] as num) * (before['reps'] as int);
      }
    }
    return {
      'today': today,
      'last': last,
      'percent': last == 0 ? null : ((today / last - 1) * 1000).round() / 10,
    };
  }

  static Map<String, Object?> _deepCopy(Map<String, Object?> value) =>
      value.map((key, v) => MapEntry(key, _copy(v)));

  static Object? _copy(Object? v) => switch (v) {
    Map() => v.map((key, value) => MapEntry(key as String, _copy(value))),
    List() => v.map(_copy).toList(),
    _ => v,
  };
}
