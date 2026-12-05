import 'dart:io';

import 'package:relentless/features/train/overview_math.dart';

import 'fake_backend.dart';
import 'recorded.dart';

/// The design canvas's block as the API answered it for a made-up account
/// (recorded.dart, scenario `training`): weeks 1 and 2 done, and Push in
/// week 3 under way.
final _training = Recorded('training');

/// Push in week 3, under way.
final String workoutId =
    _training.response('POST /api/v1/workouts')['id']! as String;

/// Push's place in the block.
final String pushTemplateId =
    _training.response('GET /api/v1/training/next')['sessionTemplateId']!
        as String;

/// Push in week 3 as the design canvas shows it: bench at two sets, 1,403 kg
/// against last week's 5,202, then the rest of Push to do. As the server
/// answers, set 3's target follows set 2 (88.2 × 7), not last week.
Map<String, Object?> pushWeek3() =>
    _training.response('POST /api/v1/workouts/', nth: 1);

/// The [index]th exercise of [pushWeek3] (from 0).
Map<String, Object?> pushExercise(int index) =>
    (pushWeek3()['exercises']! as List)[index] as Map<String, Object?>;

/// The id of the [index]th exercise entry of [pushWeek3].
String pushEntryId(int index) => pushExercise(index)['id']! as String;

/// The id of bench's set [setNo] in [pushWeek3]: 1 and 2 are logged.
String benchSetId(int setNo) =>
    ((pushExercise(0)['sets']! as List)[setNo - 1] as Map)['id']! as String;

extension FakeTraining on FakeBackend {
  /// Serves the next session, starting it, and the live session. Logged sets
  /// are applied as the server would.
  Map<String, Object?> serveTraining({
    bool underWay = false,
    Map<String, Object?>? workout,
  }) {
    var view = workout ?? pushWeek3();
    handlers['GET /api/v1/training/next'] = (_) => FakeBackend.json(200, {
      ..._training.response('GET /api/v1/training/next'),
      'activeWorkoutId': underWay ? workoutId : null,
    });
    handlers['GET /api/v1/training/preview'] = (_) => FakeBackend.json(
      200,
      _training.response('GET /api/v1/training/preview'),
    );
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
    for (final id in [benchSetId(1), benchSetId(2)]) {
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
                'loadCounted': 108.2,
                'reps': 5,
                'e1rm': 126.23,
              },
              'latest': {
                'occurredOn': '2026-11-22',
                'loadEntered': 98.2,
                'loadCounted': 98.2,
                'reps': 7,
                'e1rm': 121.11,
              },
              'target': {'loadEntered': 98.2, 'reps': 9},
            },
          ],
        });
  }
}
