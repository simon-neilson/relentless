import 'package:flutter_test/flutter_test.dart';

import '../../../helpers/api_spec.dart';

import 'package:health/health.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/health_connect/sync/hc_records.dart';
import 'package:relentless/features/health_connect/sync/session_writes.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../../helpers/app_harness.dart';
import '../../../helpers/fake_health_sync.dart';

/// A Health Connect that keeps what's written to it, by client record id.
class _FakeSink implements SessionSink {
  bool allowed = true;
  final records =
      <
        String,
        ({double version, HealthWorkoutActivityType type, String? title})
      >{};
  int writes = 0;

  @override
  Future<bool> canWrite() async => allowed;

  @override
  Future<bool> requestWrite() async => allowed;

  @override
  Future<bool> write({
    required String clientRecordId,
    required double version,
    required HealthWorkoutActivityType type,
    required DateTime start,
    required DateTime end,
    String? title,
  }) async {
    writes++;
    records[clientRecordId] = (version: version, type: type, title: title);
    return true;
  }

  @override
  Future<bool> delete(String clientRecordId) async =>
      records.remove(clientRecordId) != null;
}

// Made-up session types, held as data: one that counts as exercise, one that
// doesn't.
final _categories = [
  SessionCategoryView.fromJson(
    apiJson(
      'SessionCategoryView',
      apiJson('SessionCategoryView', {
        'id': 'c-move',
        'key': 'workout',
        'exercise': true,
        'types': [
          {
            'id': 't-lift',
            'key': 'lifting',
            'exercise': true,
            'aliases': [
              'lifting',
              'strength_training',
              'traditional_strength_training',
            ],
            'setRecords': ['weight', 'reps'],
          },
          {
            'id': 't-row',
            'key': 'row',
            'exercise': true,
            'aliases': ['rowing_machine', 'rowing'],
          },
        ],
      }),
    ),
  ),
  SessionCategoryView.fromJson(
    apiJson(
      'SessionCategoryView',
      apiJson('SessionCategoryView', {
        'id': 'c-learn',
        'key': 'learning',
        'exercise': false,
        'types': [
          {
            'id': 't-study',
            'key': 'study',
            'aliases': ['study'],
          },
        ],
      }),
    ),
  ),
];

WorkoutItem _session(
  String id,
  String typeId,
  DateTime start, {
  String? name,
}) => WorkoutItem.fromJson(
  apiJson(
    'WorkoutItem',
    apiJson('WorkoutItem', {
      'id': id,
      'name': name ?? 'Session $id',
      'status': 'FINISHED',
      'sessionTypeId': typeId,
      'occurredOn': start.toIso8601String().substring(0, 10),
      'startedAt': start.toUtc().toIso8601String(),
      'endedAt': start.add(const Duration(hours: 1)).toUtc().toIso8601String(),
    }),
  ),
);

void main() {
  final now = DateTime(2026, 12, 3, 20);
  late _FakeSink sink;
  late FakeHealthSyncSource source;
  late SharedPreferencesWithCache store;
  late List<WorkoutItem> sessions;

  setUp(() async {
    store = await phoneStorage();
    sink = _FakeSink();
    source = FakeHealthSyncSource();
    sessions = [];
  });

  SessionWrites writes() => SessionWrites(
    sink: sink,
    source: source,
    store: store,
    clock: () => now,
    sessions: (_, _) async => sessions,
    categories: () async => _categories,
    android: true,
  );

  test(
    'writes each exercise session once, by its own id, with its type',
    () async {
      final monday = DateTime(2026, 11, 30, 7);
      sessions = [
        _session('a', 't-lift', monday, name: 'Push'),
        _session('b', 't-row', monday.add(const Duration(days: 1))),
      ];

      final first = await writes().run();
      expect(first.written, 2);
      expect(sink.records.keys, {
        'relentless-workout:a',
        'relentless-workout:b',
      });
      // The first of its words that Android takes.
      expect(
        sink.records['relentless-workout:a']!.type,
        HealthWorkoutActivityType.STRENGTH_TRAINING,
      );
      expect(sink.records['relentless-workout:a']!.title, 'Push');
      expect(
        sink.records['relentless-workout:b']!.type,
        HealthWorkoutActivityType.ROWING_MACHINE,
      );

      // Nothing changed: nothing is written again.
      final again = await writes().run();
      expect(again.written, 0);
      expect(sink.writes, 2);
    },
  );

  test(
    'a changed session replaces its record, and a deleted one goes',
    () async {
      final monday = DateTime(2026, 11, 30, 7);
      sessions = [
        _session('a', 't-lift', monday),
        _session('b', 't-lift', monday.add(const Duration(days: 2))),
      ];
      await writes().run();

      sessions = [_session('a', 't-lift', monday, name: 'Renamed')];
      final run = await writes().run();

      expect(run.written, 1);
      expect(run.deleted, 1);
      expect(sink.records.keys, {'relentless-workout:a'});
      expect(sink.records['relentless-workout:a']!.title, 'Renamed');
    },
  );

  test(
    'a session another app recorded, or that is no exercise, is not written',
    () async {
      final monday = DateTime(2026, 11, 30, 7);
      sessions = [
        _session('watched', 't-lift', monday),
        _session('study', 't-study', monday.add(const Duration(days: 1))),
      ];
      source.exercises.add(
        HcExercise(
          id: 'w-1',
          start: monday.add(const Duration(minutes: 5)),
          end: monday.add(const Duration(minutes: 55)),
          exerciseType: 'STRENGTH_TRAINING',
          origin: 'com.example.watch',
        ),
      );

      final run = await writes().run();

      expect(run.written, 0);
      expect(run.skipped, 2);
      expect(sink.records, isEmpty);
    },
  );

  test('nothing is written without permission', () async {
    sink.allowed = false;
    sessions = [_session('a', 't-lift', DateTime(2026, 11, 30, 7))];

    final run = await writes().run();

    expect(run.written, 0);
    expect(sink.records, isEmpty);
  });

  test('a type maps by its own words, per platform', () {
    expect(
      workoutTypeFor([
        'lifting',
        'traditional_strength_training',
        'strength_training',
      ], android: true),
      HealthWorkoutActivityType.STRENGTH_TRAINING,
    );
    expect(
      workoutTypeFor([
        'lifting',
        'traditional_strength_training',
        'strength_training',
      ], android: false),
      HealthWorkoutActivityType.TRADITIONAL_STRENGTH_TRAINING,
    );
    expect(
      workoutTypeFor(['study'], android: true),
      HealthWorkoutActivityType.OTHER,
    );
  });
}
