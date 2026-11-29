import 'dart:io';

import 'package:relentless/features/train/overview_math.dart';

import 'fake_backend.dart';

const workoutId = '7a000000-0000-4000-8000-000000000001';
const pushTemplateId = '7b000000-0000-4000-8000-000000000001';

/// Push in week 3 as the design canvas shows it: bench at two sets of four,
/// 1,403 kg against last week's 5,202, then the rest of Push to do.
Map<String, Object?> pushWeek3() {
  Map<String, Object?> last(int n, num load, int reps) => {
    'setNo': n,
    'kind': 'WORKING',
    'loadEntered': load,
    'loadCounted': load,
    'reps': reps,
  };
  Map<String, Object?> row(
    int n,
    (num, int) before, {
    (num, int)? done,
    (num, int)? suggested,
  }) => {
    'setNo': n,
    'id': done == null ? null : 'set-$n',
    'done': done != null,
    'kind': done == null ? null : 'WORKING',
    'loadEntered': done?.$1,
    'loadCounted': done?.$1,
    'bodyweightUsed': null,
    'reps': done?.$2,
    'rpe': null,
    'notes': '',
    'completedAt': done == null ? null : '2026-11-29T07:20:00Z',
    'last': last(n, before.$1, before.$2),
    'volumeChange': done == null
        ? null
        : done.$1 * done.$2 - before.$1 * before.$2,
    'suggestion': {
      'load': (suggested ?? done ?? before).$1,
      'reps': (suggested ?? done ?? before).$2,
      'basis': 'LAST_TIME',
    },
  };
  Map<String, Object?> exercise(
    int ord,
    String name,
    String step,
    int rest,
    (int, int) range,
    List<(num, int)> lastWeek,
    num lastVolume, {
    List<Map<String, Object?>>? rows,
  }) => {
    'id': 'entry-$ord',
    'ord': ord,
    'exerciseId': 'exercise-$ord',
    'name': name,
    'equipment': 'MACHINE',
    'weightRule': 'AS_SHOWN',
    'baseLoad': null,
    'weightStep': num.parse(step),
    'muscles': ord == 0 ? ['Chest', 'Triceps'] : <String>[],
    'repMin': range.$1,
    'repMax': range.$2,
    'restSeconds': rest,
    'supersetWithNext': false,
    'swapped': false,
    'unplanned': false,
    'plannedSets': lastWeek.length,
    'setsDone': rows?.where((r) => r['done'] == true).length ?? 0,
    'volume': rows == null
        ? 0
        : rows
              .where((r) => r['done'] == true)
              .fold<num>(
                0,
                (sum, r) =>
                    sum + (r['loadCounted']! as num) * (r['reps']! as int),
              ),
    'previousVolume': lastVolume,
    'pace': rows == null
        ? {'today': 0, 'last': 0, 'percent': null}
        : {'today': 1403, 'last': 1216.6, 'percent': 15.3},
    'lastTime': [
      for (final (i, (load, reps)) in lastWeek.indexed) last(i + 1, load, reps),
    ],
    'sets':
        rows ??
        [for (final (i, s) in lastWeek.indexed) row(i + 1, s, suggested: s)],
  };
  return {
    'id': workoutId,
    'name': 'Push',
    'blockId': 'block-1',
    'weekNo': 3,
    'sessionTemplateId': pushTemplateId,
    'status': 'ACTIVE',
    'startedAt': '2026-11-29T07:12:00Z',
    'endedAt': null,
    'occurredOn': '2026-11-29',
    'notes': '',
    'volume': 1403,
    'previousVolume': 5202,
    'previousSessionId': 'week-2',
    'pace': {'today': 1403, 'last': 1216.6, 'percent': 15.3},
    'beatPrevious': false,
    'setsDone': 2,
    'setsPlanned': 18,
    'exercises': [
      exercise(
        0,
        'Unilateral Bench Machine',
        '10',
        90,
        (6, 10),
        [(98.2, 7), (88.2, 6), (78.2, 6), (68.2, 7)],
        2163.2,
        rows: [
          row(1, (98.2, 7), done: (98.2, 8)),
          row(2, (88.2, 6), done: (88.2, 7)),
          row(3, (78.2, 6), suggested: (78.2, 6)),
          row(4, (68.2, 7), suggested: (68.2, 7)),
        ],
      ),
      exercise(
        1,
        'Incline smith press',
        '2.5',
        90,
        (6, 10),
        [(40, 11), (40, 7), (35, 6), (30, 8)],
        1170,
      ),
      exercise(
        2,
        'Cable flies flat',
        '3.5',
        60,
        (8, 12),
        [(20.3, 10), (20.3, 10), (20.2, 10)],
        608,
      ),
    ],
    'summary': null,
  };
}

extension FakeTraining on FakeBackend {
  /// Serves the next session, starting it, and the live session. Logged sets
  /// are applied as the server would.
  Map<String, Object?> serveTraining({bool underWay = false}) {
    var view = pushWeek3();
    handlers['GET /api/v1/training/next'] = (_) => FakeBackend.json(200, {
      'blockId': 'block-1',
      'blockName': 'Block 4',
      'weekNo': 3,
      'weeks': 4,
      'sessionTemplateId': pushTemplateId,
      'name': 'Push',
      'exercises': 5,
      'sets': 18,
      'volumeToBeat': 5202.2,
      'previousSessionId': 'week-2',
      'blockComplete': false,
      'activeWorkoutId': underWay ? workoutId : null,
    });
    handlers['POST /api/v1/workouts'] = (_) => FakeBackend.json(201, view);
    handlers['GET /api/v1/workouts/$workoutId'] = (_) =>
        FakeBackend.json(200, view);
    handlers['POST /api/v1/workouts/$workoutId/sets'] = (request) {
      final body = request.body! as Map;
      view = OverviewMath.logSet(
        view,
        entryId: body['workoutExerciseId'] as String,
        setNo: body['setNo'] as int,
        setId: body['id'] as String,
        entered: body['loadEntered'] as num,
        reps: body['reps'] as int,
        kind: body['kind'] as String,
        at: DateTime.parse(body['completedAt'] as String),
      );
      return FakeBackend.json(200, view);
    };
    return view;
  }

  /// Makes logging a set fail as if there were no connection.
  void dropSets() {
    handlers['POST /api/v1/workouts/$workoutId/sets'] = (_) =>
        throw const SocketException('No connection');
  }
}

extension FakeLibrary on FakeBackend {
  /// Serves a small library, the muscles, and saving exercises and blocks.
  void serveLibrary() {
    final exercises = <Map<String, Object?>>[
      {
        'id': 'ex-bench',
        'name': 'Unilateral Bench Machine',
        'aliases': <String>[],
        'equipment': 'MACHINE',
        'weightRule': 'AS_SHOWN',
        'baseLoad': null,
        'weightStep': 10,
        'defaultRestSeconds': 90,
        'notes': '',
        'reviewed': true,
        'muscles': [
          {
            'muscleId': 'm-chest',
            'key': 'mid_chest',
            'name': 'Mid chest',
            'groupKey': 'chest',
            'role': 'PRIMARY',
          },
        ],
        'archivedAt': null,
        'mergedIntoId': null,
      },
      {
        'id': 'ex-bss',
        'name': 'Bulgarian Split Squats (smith)',
        'aliases': <String>[],
        'equipment': 'SMITH',
        'weightRule': 'AS_SHOWN',
        'baseLoad': null,
        'weightStep': 5,
        'defaultRestSeconds': 120,
        'notes': '',
        'reviewed': false,
        'muscles': [
          {
            'muscleId': 'm-quads',
            'key': 'quads',
            'name': 'Quads',
            'groupKey': 'legs',
            'role': 'PRIMARY',
          },
        ],
        'archivedAt': null,
        'mergedIntoId': null,
      },
    ];
    handlers['GET /api/v1/exercises'] = (_) =>
        FakeBackend.json(200, {'exercises': exercises});
    for (final e in exercises) {
      handlers['GET /api/v1/exercises/${e['id']}'] = (_) =>
          FakeBackend.json(200, e);
      handlers['PATCH /api/v1/exercises/${e['id']}'] = (request) {
        e.addAll(
          (request.body! as Map).cast<String, Object?>()..remove('muscles'),
        );
        return FakeBackend.json(200, e);
      };
    }
    handlers['POST /api/v1/exercises'] = (request) => FakeBackend.json(201, {
      ...exercises.first,
      ...(request.body! as Map).cast<String, Object?>(),
      'id': 'ex-new',
      'muscles': <Object?>[],
    });
    handlers['GET /api/v1/muscles'] = (_) => FakeBackend.json(200, {
      'groups': [
        {
          'id': 'g-chest',
          'key': 'chest',
          'name': 'Chest',
          'custom': false,
          'muscles': [
            {
              'id': 'm-chest',
              'key': 'mid_chest',
              'name': 'Mid chest',
              'custom': false,
            },
          ],
        },
        {
          'id': 'g-legs',
          'key': 'legs',
          'name': 'Legs',
          'custom': false,
          'muscles': [
            {'id': 'm-quads', 'key': 'quads', 'name': 'Quads', 'custom': false},
          ],
        },
      ],
    });
    handlers['GET /api/v1/blocks'] = (_) =>
        FakeBackend.json(200, {'blocks': <Object?>[]});
    handlers['POST /api/v1/blocks'] = (request) => FakeBackend.json(201, {
      ...(request.body! as Map).cast<String, Object?>(),
      'id': 'block-new',
      'status': 'ACTIVE',
      'sessions': <Object?>[],
    });
    handlers['GET /api/v1/training/next'] = (_) => FakeBackend.json(200, {
      'blockId': null,
      'blockName': null,
      'weekNo': null,
      'weeks': null,
      'sessionTemplateId': null,
      'name': null,
      'exercises': 0,
      'sets': 0,
      'volumeToBeat': null,
      'previousSessionId': null,
      'blockComplete': false,
      'activeWorkoutId': null,
    });
  }
}
