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
    // Only a set of weight and reps has a weight counted and a volume
    // (FR-TRN-40); other sets carry their own figures.
    final kg = entered == null ? null : unit.toKg(entered);
    final counted = _counted(exercise, kg, bodyweight);
    final row = _rowFor(exercise, setNo);
    final wasCounting = row['done'] == true && row['kind'] != 'WARMUP';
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
    final weighted = counts && counted != null && reps != null;
    final newVolume = weighted ? counted * reps : 0;
    row['volumeChange'] = weighted ? _volumeChange(row, newVolume) : null;
    _addUp(
      copy,
      exercise,
      oldVolume: oldVolume,
      newVolume: newVolume,
      sets: _setsCountedChange(counts: counts, wasCounting: wasCounting),
    );
    return copy;
  }

  /// The weight [kg] counts as under [exercise]'s rule (FR-TRN-41), with
  /// the body's weight or the exercise's fixed base, which it gives in its
  /// own unit.
  static num? _counted(
    Map<String, Object?> exercise,
    num? kg,
    num? bodyweight,
  ) {
    if (kg == null) return null;
    final rule = WeightRule.parse(exercise['weightRule'] as String?);
    final base = exercise['baseLoad'] as num?;
    final unit = WeightUnit.from(exercise['weightUnit']) ?? WeightUnit.kg;
    return rule.counted(
          kg,
          bodyweight: bodyweight,
          base: base == null ? null : unit.toKg(base),
        ) ??
        kg.toDouble();
  }

  /// Set [setNo]'s row in [exercise], added when the set is new.
  static Map<String, Object?> _rowFor(
    Map<String, Object?> exercise,
    int setNo,
  ) {
    final sets = (exercise['sets'] as List).cast<Map<String, Object?>>();
    if (sets.where((s) => s['setNo'] == setNo).firstOrNull case final row?) {
      return row;
    }
    final row = <String, Object?>{'setNo': setNo, 'notes': ''};
    sets.add(row);
    exercise['plannedSets'] = setNo;
    return row;
  }

  /// A set's volume against the same set last time, or null with nothing
  /// to compare.
  static num? _volumeChange(Map<String, Object?> row, num volume) {
    final last = row['last'] as Map<String, Object?>?;
    return last != null && last['loadCounted'] != null
        ? volume - _volume(last)
        : null;
  }

  /// A set corrected into or out of a warm-up changes the sets counted.
  static int _setsCountedChange({
    required bool counts,
    required bool wasCounting,
  }) => counts == wasCounting ? 0 : (counts ? 1 : -1);

  /// Swaps [oldVolume] for [newVolume] and adds [sets] in [exercise] and the
  /// session [copy], and works out their pace again.
  static void _addUp(
    Map<String, Object?> copy,
    Map<String, Object?> exercise, {
    required num oldVolume,
    required num newVolume,
    required int sets,
  }) {
    exercise['volume'] =
        (exercise['volume'] as num? ?? 0) - oldVolume + newVolume;
    if (sets != 0) {
      exercise['setsDone'] = (exercise['setsDone'] as int? ?? 0) + sets;
      copy['setsDone'] = (copy['setsDone'] as int? ?? 0) + sets;
    }
    final exercises = (copy['exercises'] as List).cast<Map<String, Object?>>();
    exercise['pace'] = _pace([exercise]);
    copy['volume'] = (copy['volume'] as num? ?? 0) - oldVolume + newVolume;
    copy['pace'] = _pace(exercises);
    final previous = copy['previousVolume'] as num?;
    copy['beatPrevious'] =
        previous != null && (copy['volume'] as num) > previous;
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
        'quantities': _quantities(exercises),
      };
    return copy;
  }

  /// The time, distance and count in the done sets, as the server totals
  /// them for a session's summary.
  static Map<String, Object?> _quantities(
    List<Map<String, Object?>> exercises,
  ) {
    var seconds = 0;
    num meters = 0;
    var count = 0;
    for (final exercise in exercises) {
      for (final row
          in (exercise['sets'] as List? ?? const [])
              .cast<Map<String, Object?>>()) {
        if (row['done'] != true) continue;
        seconds += row['durationSeconds'] as int? ?? 0;
        meters += row['distanceMeters'] as num? ?? 0;
        count += row['count'] as int? ?? 0;
      }
    }
    return {'seconds': seconds, 'meters': meters, 'count': count};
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
