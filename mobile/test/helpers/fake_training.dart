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
    int rest = 90,
  }) => {
    'setNo': n,
    'restSeconds': rest,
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
          // Set 1's rest is the block's 90 s; set 2's was changed to 2:00,
          // and the sets after it follow it (FR-TRN-27).
          row(1, (98.2, 7), done: (98.2, 8)),
          row(2, (88.2, 6), done: (88.2, 7), rest: 120),
          row(3, (78.2, 6), suggested: (78.2, 6), rest: 120),
          row(4, (68.2, 7), suggested: (68.2, 7), rest: 120),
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
  Map<String, Object?> serveTraining({
    bool underWay = false,
    Map<String, Object?>? workout,
  }) {
    var view = workout ?? pushWeek3();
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
    handlers['GET /api/v1/training/preview'] = (_) =>
        FakeBackend.json(200, pushWeek3());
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
        entered: body['loadEntered'] as num?,
        reps: body['reps'] as int?,
        seconds: body['durationSeconds'] as int?,
        meters: body['distanceMeters'] as num?,
        count: body['count'] as int?,
        value: body['value'] as num?,
        kind: body['kind'] as String,
        rpe: body['rpe'] as num?,
        rest: body['restSecondsActual'] as int?,
        restOff: body['restOff'] == true,
        at: DateTime.parse(body['completedAt'] as String),
      );
      return FakeBackend.json(200, view);
    };
    // Correcting a set already logged (FR-TRN-08).
    for (final id in ['set-1', 'set-2']) {
      handlers['PATCH /api/v1/sets/$id'] = (request) {
        final body = request.body! as Map;
        final exercises = (view['exercises']! as List)
            .cast<Map<String, Object?>>();
        for (final e in exercises) {
          for (final s in (e['sets']! as List).cast<Map<String, Object?>>()) {
            if (s['id'] != id) continue;
            view = OverviewMath.logSet(
              view,
              entryId: e['id'] as String,
              setNo: s['setNo'] as int,
              setId: id,
              entered: body['loadEntered'] as num?,
              reps: body['reps'] as int?,
              kind: body['kind'] as String,
              rpe: body['clearRpe'] == true
                  ? null
                  : body['rpe'] as num? ?? s['rpe'] as num?,
              rest:
                  body['restSecondsActual'] as int? ?? s['restSeconds'] as int?,
              at: DateTime.parse(s['completedAt'] as String),
            );
            return FakeBackend.json(200, view);
          }
        }
        return FakeBackend.json(404, const {});
      };
    }
    return view;
  }

  /// Makes the training API fail as if there were no connection.
  void dropTraining() {
    for (final key in [
      'GET /api/v1/training/next',
      'GET /api/v1/training/preview',
      'POST /api/v1/workouts',
    ]) {
      handlers[key] = (_) => throw const SocketException('No connection');
    }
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
    handlers['GET /api/v1/exercises/duplicates'] = (_) =>
        FakeBackend.json(200, {'groups': <Object?>[]});
    // Each exercise's history at a glance (FR-TRN-47): the bench is done,
    // the split squats not yet.
    handlers['GET /api/v1/training/reports/exercises'] = (_) =>
        FakeBackend.json(200, {
          'exercises': [
            {
              'exerciseId': 'ex-bench',
              'sessions': 2,
              'sets': 2,
              'firstDone': '2026-11-15',
              'lastDone': '2026-11-22',
              'lastBest': {
                'loadEntered': 98.2,
                'loadCounted': 98.2,
                'reps': 7,
                'occurredOn': '2026-11-22',
                'setId': 'set-w2-1',
                'workoutId': 'w-2',
              },
              'heaviestLoad': 108.2,
            },
          ],
        });
    handlers['GET /api/v1/training/reports/exercises/ex-bss'] = (_) =>
        FakeBackend.json(200, {
          'exerciseId': 'ex-bss',
          'name': 'Bulgarian Split Squats (smith)',
          'weightRule': 'AS_SHOWN',
          'history': <Object?>[],
          'bestSets': <Object?>[],
          'quantities': ['WEIGHT', 'REPS'],
          'records': {'mostRepsAtLoad': <Object?>[]},
          'stallWeeks': 0,
        });
    handlers['POST /api/v1/exercises'] = (request) => FakeBackend.json(201, {
      ...exercises.first,
      ...(request.body! as Map).cast<String, Object?>(),
      'id': 'ex-new',
      'muscles': <Object?>[],
    });
    final starters = <Map<String, Object?>>[
      {
        'key': 'lateral_raise',
        'name': 'Dumbbell Lateral Raise',
        'aliases': ['Lateral Raise'],
        'equipment': 'DUMBBELL',
        'weightRule': 'DUMBBELL_PAIR',
        'weightStep': 2,
        'notes': '',
        'muscles': [
          {
            'muscleId': 'm-side',
            'key': 'side_delts',
            'name': 'Side delts',
            'groupKey': 'shoulders',
            'role': 'PRIMARY',
          },
        ],
      },
    ];
    handlers['GET /api/v1/exercises/catalog'] = (_) => FakeBackend.json(200, {
      'exercises': starters,
      'credit': 'Starter exercises checked against free-exercise-db.',
    });
    handlers['POST /api/v1/exercises/catalog/lateral_raise'] = (_) =>
        FakeBackend.json(
          200,
          {
            ...exercises.first,
            ...starters.first,
            'id': 'ex-raise',
            'defaultRestSeconds': 90,
            'reviewed': true,
            'catalogKey': 'lateral_raise',
          }..remove('key'),
        );
    handlers['GET /api/v1/blocks/templates'] = (_) => FakeBackend.json(200, {
      'templates': [
        {
          'key': 'ppl',
          'name': 'Push/Pull/Legs',
          'description': 'Three sessions in rotation.',
          'weeks': 4,
          'sessions': [
            {
              'name': 'Push',
              'exercises': ['Unilateral Bench Machine'],
            },
            {'name': 'Pull', 'exercises': <String>[]},
            {
              'name': 'Legs',
              'exercises': ['Bulgarian Split Squats (smith)'],
            },
          ],
        },
      ],
    });
    Map<String, Object?> drafted(String id, String name, int sets, int? rest) =>
        {
          'exerciseId': id,
          'exerciseName': name,
          'weightRule': 'AS_SHOWN',
          'weightStep': 5,
          'defaultRestSeconds': 90,
          'sets': sets,
          'repMin': 6,
          'repMax': 10,
          'restSeconds': rest,
        };
    handlers['POST /api/v1/blocks/templates/ppl/draft'] = (_) =>
        FakeBackend.json(200, {
          'name': 'Push/Pull/Legs',
          'weeks': 4,
          'sessions': [
            {
              'name': 'Push',
              'exercises': [
                drafted('ex-bench', 'Unilateral Bench Machine', 4, 180),
              ],
            },
            {'name': 'Pull', 'exercises': <Object?>[]},
            {
              'name': 'Legs',
              'exercises': [
                drafted('ex-bss', 'Bulgarian Split Squats (smith)', 3, null),
              ],
            },
          ],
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

extension FakeReports on FakeBackend {
  /// The block grid and reports, with Push as the canvas's Block grid shows it.
  void serveReports() {
    Map<String, Object?> cell(
      int week,
      String status,
      num? volume,
      num? previous,
      num? pct, {
      num? progress,
    }) => {
      'week': week,
      'status': status,
      'workoutId': volume == null ? null : 'w-$week',
      'occurredOn': volume == null ? null : '2026-11-1$week',
      'volume': volume,
      'previousVolume': previous,
      'percentChange': pct,
      'progress': progress,
    };
    Map<String, Object?> exCell(
      int week,
      num? volume,
      num? pct,
      List<(num, int)> sets,
    ) => {
      'week': week,
      'volume': volume,
      'previousVolume': null,
      'percentChange': pct,
      'sets': [
        for (final (l, r) in sets)
          {'loadEntered': l, 'reps': r, 'kind': 'WORKING'},
      ],
    };
    handlers['GET /api/v1/training/block-grid'] = (_) => FakeBackend.json(200, {
      'blockId': 'block-1',
      'name': 'Block 4',
      'weeks': 4,
      'status': 'ACTIVE',
      'sessions': [
        {
          'sessionTemplateId': 'push',
          'name': 'Push',
          'cells': [
            cell(1, 'DONE', 5235, 4678, 11.9),
            cell(2, 'DONE', 5202, 5235, -0.6),
            cell(3, 'LIVE', 1403, 5202, null, progress: 0.2697),
            cell(4, 'NOT_DONE', null, null, null),
          ],
          'exercises': [
            {
              'exerciseId': 'bench',
              'name': 'Unilateral Bench Machine',
              'cells': [
                exCell(1, 2382, 8.9, const []),
                exCell(2, 2163, -9.2, const [
                  (98.2, 7),
                  (88.2, 6),
                  (78.2, 6),
                  (68.2, 7),
                ]),
                exCell(3, 1403, null, const [(98.2, 8), (88.2, 7)]),
                exCell(4, null, null, const []),
              ],
            },
          ],
        },
        {
          'sessionTemplateId': 'pull',
          'name': 'Pull',
          'cells': [
            cell(1, 'DONE', 10967, 10308, 6.4),
            cell(2, 'DONE', 10718, 10967, -2.3),
            cell(3, 'NOT_DONE', null, null, null),
            cell(4, 'NOT_DONE', null, null, null),
          ],
          'exercises': <Object?>[],
        },
      ],
      'weekTotals': [
        {
          'week': 1,
          'volume': 16202,
          'previousVolume': null,
          'percentChange': null,
          'sessionsDone': 2,
          'sessionsPlanned': 5,
        },
        {
          'week': 2,
          'volume': 15920,
          'previousVolume': 16202,
          'percentChange': -1.7,
          'sessionsDone': 2,
          'sessionsPlanned': 5,
        },
        {
          'week': 3,
          'volume': 1403,
          'previousVolume': null,
          'percentChange': null,
          'sessionsDone': 0,
          'sessionsPlanned': 5,
        },
        {
          'week': 4,
          'volume': 0,
          'previousVolume': null,
          'percentChange': null,
          'sessionsDone': 0,
          'sessionsPlanned': 5,
        },
      ],
      'blockVolume': 33525,
      'previousBlockId': null,
      'previousBlockVolume': null,
      'blockPercentChange': null,
      'sessionsDone': 4,
      'sessionsPlanned': 20,
    });
    handlers['GET /api/v1/training/reports/exercises/ex-bench'] = (_) =>
        FakeBackend.json(200, {
          'exerciseId': 'ex-bench',
          'name': 'Unilateral Bench Machine',
          'weightRule': 'AS_SHOWN',
          'history': [
            {
              'workoutId': 'w-1',
              'occurredOn': '2026-11-15',
              'sessionName': 'Push',
              'weekNo': 1,
              'sets': [
                {
                  'id': 'set-w1-1',
                  'workoutExerciseId': 'we-1',
                  'setNo': 1,
                  'loadEntered': 108.2,
                  'enteredAmount': 108.2,
                  'enteredUnit': 'KG',
                  'loadCounted': 108.2,
                  'reps': 5,
                  'kind': 'WORKING',
                },
              ],
              'topLoad': 108.2,
              'bestE1rm': 126.23,
              'volume': 2382.4,
            },
            {
              'workoutId': 'w-2',
              'occurredOn': '2026-11-22',
              'sessionName': 'Push',
              'weekNo': 2,
              'sets': [
                {
                  'id': 'set-w2-1',
                  'workoutExerciseId': 'we-2',
                  'setNo': 1,
                  'loadEntered': 98.2,
                  'enteredAmount': 98.2,
                  'enteredUnit': 'KG',
                  'loadCounted': 98.2,
                  'reps': 7,
                  'kind': 'WORKING',
                },
              ],
              'topLoad': 98.2,
              'bestE1rm': 121.11,
              'volume': 2163.2,
            },
          ],
          'bestSets': <Object?>[],
          'quantities': ['WEIGHT', 'REPS'],
          'records': {
            'heaviestLoad': 108.2,
            'heaviestSet': {
              'loadEntered': 108.2,
              'enteredAmount': 108.2,
              'enteredUnit': 'KG',
              'loadCounted': 108.2,
              'reps': 5,
              'occurredOn': '2026-11-15',
              'setId': 'set-w1-1',
              'workoutId': 'w-1',
            },
            'bestE1rm': 126.23,
            'bestVolume': 2382.4,
            'bestVolumeWorkoutId': 'w-1',
            'bestVolumeOn': '2026-11-15',
            'mostRepsAtLoad': [
              {
                'load': 98.2,
                'reps': 7,
                'occurredOn': '2026-11-22',
                'setId': 'set-w2-1',
                'workoutId': 'w-2',
              },
            ],
          },
          'stallWeeks': 1,
        });
    Map<String, Object?> row(
      String key,
      String name,
      String group,
      num volume,
    ) => {
      'key': key,
      'name': name,
      'groupKey': group,
      'sets': [4],
      'volume': [volume],
      'averageWeeklySets': 4,
      'averageWeeklyVolume': volume,
    };
    handlers['GET /api/v1/training/reports/muscles'] = (request) {
      final group = request.options.queryParameters['by'] == 'group';
      return FakeBackend.json(200, {
        'by': group ? 'group' : 'muscle',
        'weeks': ['2026-11-23'],
        'rows': group
            ? [
                row('chest', 'Chest', 'chest', 2163.2),
                row('arms', 'Arms', 'arms', 1081.6),
                // Not worked in the period, so Reports leaves it out.
                {...row('back', 'Back', 'back', 0), 'averageWeeklySets': 0},
              ]
            : [
                row('mid_chest', 'Mid chest', 'chest', 2163.2),
                row('triceps', 'Triceps', 'arms', 1081.6),
              ],
        'bodyMap': [
          {'muscleKey': 'mid_chest', 'intensity': 1.0},
          {'muscleKey': 'triceps', 'intensity': 0.5},
        ],
        'secondaryWeight': 0.5,
      });
    };
    handlers['GET /api/v1/training/reports/sessions'] = (_) =>
        FakeBackend.json(200, {
          'blockId': 'block-1',
          'blockName': 'Block 4',
          'sessions': [
            {
              'name': 'Push',
              'weeks': [
                {'week': 1, 'volume': 5235, 'percentChange': 11.9},
                {'week': 2, 'volume': 5202, 'percentChange': -0.6},
                {'week': 3, 'volume': null, 'percentChange': null},
              ],
            },
            // Not done yet, so Reports leaves it out.
            {
              'name': 'Legs',
              'weeks': [
                {'week': 1, 'volume': null, 'percentChange': null},
              ],
            },
          ],
          'blockVolume': 33525,
          'previousBlockId': 'block-3',
          'previousBlockName': 'Block 3',
          'previousBlockVolume': 31000,
          'blockPercentChange': 8.1,
          'sessionsDone': 4,
          'sessionsPlanned': 20,
          'stallWeeks': 3,
          'stalls': [
            {
              'exerciseId': 'ex-bench',
              'name': 'Unilateral Bench Machine',
              'weeks': 3,
              'best': {
                'occurredOn': '2026-11-15',
                'loadEntered': 108.2,
                'enteredAmount': 108.2,
                'enteredUnit': 'KG',
                'loadCounted': 108.2,
                'reps': 5,
                'e1rm': 126.23,
              },
              'latest': {
                'occurredOn': '2026-11-22',
                'loadEntered': 98.2,
                'enteredAmount': 98.2,
                'enteredUnit': 'KG',
                'loadCounted': 98.2,
                'reps': 7,
                'e1rm': 121.11,
              },
              'target': {
                'loadEntered': 98.2,
                'enteredAmount': 98.2,
                'enteredUnit': 'KG',
                'reps': 9,
              },
            },
          ],
        });
  }
}
