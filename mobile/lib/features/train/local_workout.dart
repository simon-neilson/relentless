import '../../api/generated/relentless_api.dart';

/// A session as the phone holds it, read as the API's [WorkoutView].
///
/// The phone edits its own copy of a session while it's on, offline too, and
/// keeps it across restarts. The rows it adds itself (an exercise picked
/// mid-session, an extra set, warm-ups) and a session kept by an older version
/// of the app lack some of the fields the server always sends, so those are
/// filled with plain values before it's read: nothing done, nothing to
/// compare with, the exercise's plainest settings. A field the copy has is
/// never changed.
WorkoutView workoutFromLocal(Map<String, Object?> json) =>
    WorkoutView.fromJson(localWorkoutJson(json));

/// [json] with the fields [workoutFromLocal] fills in.
Map<String, Object?> localWorkoutJson(Map<String, Object?> json) => {
  ..._fill(json, _workout),
  if (json['exercises'] case final List<Object?> exercises)
    'exercises': [
      for (final exercise in exercises)
        if (exercise case final Map<String, Object?> e)
          {
            ..._fill(e, _exercise),
            if (e['sets'] case final List<Object?> sets)
              'sets': [
                for (final set in sets)
                  if (set case final Map<String, Object?> s)
                    _fill(s, _set)
                  else
                    set,
              ],
          }
        else
          exercise,
    ],
};

Map<String, Object?> _fill(
  Map<String, Object?> json,
  Map<String, Object?> plain,
) => {
  ...json,
  for (final MapEntry(:key, :value) in plain.entries)
    if (json[key] == null) key: value,
};

const _pace = <String, Object?>{'today': 0, 'last': 0};

const _workout = <String, Object?>{
  'beatPrevious': false,
  'exercises': <Object?>[],
  'name': '',
  'notes': '',
  'pace': _pace,
  'prompts': <Object?>[],
  'setsDone': 0,
  'setsPlanned': 0,
  'volume': 0,
};

const _exercise = <String, Object?>{
  'equipment': 'OTHER',
  'lastTime': <Object?>[],
  'muscles': <Object?>[],
  'name': '',
  'notes': '',
  'ord': 0,
  'pace': _pace,
  'plannedSets': 0,
  'records': <Object?>[],
  'repMin': 0,
  'repMax': 0,
  'restAfter': true,
  'restSeconds': 0,
  'sets': <Object?>[],
  'setsDone': 0,
  'supersetWithNext': false,
  'swapped': false,
  'unplanned': false,
  'volume': 0,
  'warmupSets': 0,
  'weightRule': 'AS_SHOWN',
  'weightStep': 2.5,
  'weightStepLearned': false,
  'weightUnit': 'KG',
};

const _set = <String, Object?>{
  'done': false,
  'notes': '',
  'restOff': false,
  'restSeconds': 0,
};
