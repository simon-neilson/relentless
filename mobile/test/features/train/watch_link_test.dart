import 'dart:convert';

import '../../helpers/api_spec.dart';

import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/features/train/effort.dart';
import 'package:relentless/features/train/live_session.dart';
import 'package:relentless/features/train/rest_buzz.dart';
import 'package:relentless/features/train/watch_link.dart';
import 'package:relentless/features/train/watch_settings.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';
import '../../helpers/fake_training.dart';

/// The operations, as the link holds them.
final watchOpsTestProvider = Provider(WatchOps.new);

/// The phone's side of the watch link (SPEC §8.9): the watch's operations go
/// through the live session's own code, a repeat changes nothing, and the
/// session goes to the watch in WorkoutView's own names.
void main() {
  late FakeBackend backend;
  late ProviderContainer container;

  setUp(() async {
    backend = FakeBackend()..serveTraining(underWay: true);
    final store = await phoneStorage();
    container = ProviderContainer(
      overrides: [
        ...fakeOverrides(
          store: store,
          backend: backend,
          deviceAuth: FakeDeviceAuth(),
        ),
        clockProvider.overrideWithValue(() => DateTime.utc(2026, 11, 29, 8)),
      ],
    );
    addTearDown(container.dispose);
    await container.read(liveSessionProvider.notifier).open(workoutId);
    // What's still on its way reaches the fake server before it closes.
    addTearDown(() => container.read(liveSessionProvider.notifier).sync());
  });

  WatchOps ops() => container.read(watchOpsTestProvider);
  LiveSessionState session() => container.read(liveSessionProvider);
  Iterable<Map<Object?, Object?>> logged() => backend.requests
      .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
      .map((r) => r.body! as Map<Object?, Object?>);

  Map<String, Object?> log(String id, {int setNo = 3, String? setId}) => {
    'v': 1,
    'op': 'log',
    'id': id,
    'entryId': 'entry-0',
    'setNo': setNo,
    'setId': setId ?? 'watch-set-$setNo',
    'kind': 'WORKING',
    'enteredAmount': 80.0,
    'reps': 6,
    'at': '2026-11-29T07:40:00Z',
  };

  test('a set logged on the watch is logged as on the phone, with its id and '
      'time, and moves on', () async {
    final ack = await ops().apply(log('op-1'));
    expect(ack, {'v': 1, 'id': 'op-1', 'ok': true});
    await container.read(liveSessionProvider.notifier).sync();

    final body = logged().single;
    expect(body['id'], 'watch-set-3');
    expect(body['setNo'], 3);
    expect(body['loadEntered'], 80.0);
    expect(body['reps'], 6);
    expect(body['completedAt'], '2026-11-29T07:40:00.000Z');
    // Set 4 is up next, as the phone moves on.
    expect(session().currentSetNo, 4);
  });

  test('the heart rate the watch measured over a set goes with it', () async {
    await ops().apply({
      ...log('op-hr'),
      'heartRateAvg': 118,
      'heartRateMax': 131,
    });
    await container.read(liveSessionProvider.notifier).sync();

    final body = logged().single;
    expect(body['heartRateAvg'], 118);
    expect(body['heartRateMax'], 131);
  });

  test('finishing on the watch sends its burn and heart rate, to be compared '
      'with the other devices', () async {
    backend.handlers['POST /api/v1/workouts/$workoutId/finish'] = (_) =>
        FakeBackend.json(200, {
          ...session().view!,
          'status': 'FINISHED',
          'endedAt': '2026-11-29T08:00:00Z',
        });
    final ack = await ops().apply({
      'v': 1,
      'op': 'finish',
      'id': 'op-end',
      'workoutId': workoutId,
      'at': '2026-11-29T08:00:00Z',
      'kcal': 412.4,
      'heartRateAvg': 112,
      'heartRateMax': 158,
    });
    expect(ack['ok'], true);
    final body =
        backend.requests
                .where(
                  (r) => r.key == 'POST /api/v1/workouts/$workoutId/finish',
                )
                .single
                .body!
            as Map<Object?, Object?>;
    expect(body['wearKcal'], 412);
    expect(body['heartRateAvg'], 112);
    expect(body['heartRateMax'], 158);
  });

  test('an operation sent twice is answered the same and done once', () async {
    final first = await ops().apply(log('op-1'));
    final again = await ops().apply(log('op-1'));
    expect(again, first);
    await container.read(liveSessionProvider.notifier).sync();
    expect(logged(), hasLength(1));
  });

  test('a set logged on the phone first stands', () async {
    // Set 2 was logged on the phone.
    final ack = await ops().apply(log('op-2', setNo: 2));
    expect(ack['ok'], false);
    expect(ack['problem'], 'logged-already');
    expect(logged(), isEmpty);
  });

  test('a set already logged, changed on the watch, is saved as an '
      'edit', () async {
    // Set 2 was logged on the phone.
    final setId = session().workout!.exercises.first.sets
        .firstWhere((s) => s.setNo == 2)
        .id!;
    final ack = await ops().apply({
      'v': 1,
      'op': 'fix',
      'id': 'op-f1',
      'entryId': 'entry-0',
      'setNo': 2,
      'enteredAmount': 77.5,
      'reps': 5,
    });
    expect(ack['ok'], true);
    final row = session().workout!.exercises.first.sets.firstWhere(
      (s) => s.setNo == 2,
    );
    expect(row.reps, 5);
    await container.read(liveSessionProvider.notifier).sync();
    final patch = backend.requests
        .where((r) => r.key == 'PATCH /api/v1/sets/$setId')
        .single
        .body!;
    expect(patch, containsPair('reps', 5));
  });

  test('a set not logged yet is not fixed from the watch', () async {
    final ack = await ops().apply({
      'v': 1,
      'op': 'fix',
      'id': 'op-f2',
      'entryId': 'entry-0',
      'setNo': 3,
      'reps': 5,
    });
    expect(ack['problem'], 'unknown-set');
  });

  test('discarding on the watch discards the session on the phone', () async {
    backend.prefixHandlers['DELETE /api/v1/workouts/'] = (_) =>
        ResponseBody.fromString('', 204);
    final other = await ops().apply({
      'v': 1,
      'op': 'discard',
      'id': 'op-d0',
      'workoutId': 'another-session',
    });
    expect(other['problem'], 'no-session');
    expect(session().workout, isNotNull);
    final ack = await ops().apply({
      'v': 1,
      'op': 'discard',
      'id': 'op-d1',
      'workoutId': workoutId,
    });
    expect(ack['ok'], true);
    expect(session().workout, isNull);
    expect(
      backend.requests.where(
        (r) => r.key == 'DELETE /api/v1/workouts/$workoutId',
      ),
      hasLength(1),
    );
  });

  test('discarding on the watch a session the server no longer has clears '
      'it, once', () async {
    // Discarded on another device already: the server has no such session.
    backend.prefixHandlers['DELETE /api/v1/workouts/'] = (_) =>
        FakeBackend.json(404, {'status': 404, 'detail': 'No such session'});
    final store = container.read(deviceStoreProvider);
    await store.setString(
      DeviceKeys.trainingNext,
      jsonEncode({'blockId': 'block-1', 'activeWorkoutId': workoutId}),
    );

    final ack = await ops().apply({
      'v': 1,
      'op': 'discard',
      'id': 'op-gone',
      'workoutId': workoutId,
    });

    // Done, so the watch stops sending it, and the phone lets it go.
    expect(ack['ok'], true);
    expect(session().workout, isNull);
    expect(session().pending, 0);
    expect(store.getString(DeviceKeys.trainingSession), isNull);
    await pumpEventQueue();
    final next = jsonDecode(store.getString(DeviceKeys.trainingNext)!) as Map;
    expect(next.containsKey('activeWorkoutId'), isFalse);
  });

  test('finishing on the watch a session the server no longer has is turned '
      'down once, and the phone lets it go', () async {
    backend.handlers['POST /api/v1/workouts/$workoutId/finish'] = (_) =>
        FakeBackend.json(404, {'status': 404, 'detail': 'No such session'});
    final op = {
      'v': 1,
      'op': 'finish',
      'id': 'op-end-gone',
      'workoutId': workoutId,
      'at': '2026-11-29T08:00:00Z',
    };

    final ack = await ops().apply(op);
    expect(ack['ok'], false);
    expect(ack['problem'], 'gone');
    expect(session().workout, isNull);
    // Sent again, it's answered the same without asking the server.
    expect(await ops().apply(op), ack);
    expect(
      backend.requests.where(
        (r) => r.key == 'POST /api/v1/workouts/$workoutId/finish',
      ),
      hasLength(1),
    );
  });

  test('a set ahead changed on the watch carries forward', () async {
    final ack = await ops().apply({
      'v': 1,
      'op': 'save',
      'id': 'op-3',
      'entryId': 'entry-0',
      'setNo': 3,
      'load': 75.0,
      'reps': 8,
    });
    expect(ack['ok'], true);
    final sets = session().workout!.exercises.first.sets;
    for (final setNo in [3, 4]) {
      final row = sets.firstWhere((s) => s.setNo == setNo);
      expect(row.suggestion?.amount, 75.0);
      expect(row.suggestion?.reps, 8);
    }
  });

  test('the rest after a set changed on the watch is kept with it', () async {
    final ack = await ops().apply({
      'v': 1,
      'op': 'rest',
      'id': 'op-4',
      'entryId': 'entry-0',
      'setNo': 2,
      'restSeconds': 150,
    });
    expect(ack['ok'], true);
    final sets = session().workout!.exercises.first.sets;
    expect(sets.map((s) => s.restSeconds), [90, 150, 150, 150]);
  });

  test(
    'how hard a set was, given on the watch after it, is kept with it',
    () async {
      final ack = await ops().apply({
        'v': 1,
        'op': 'effort',
        'id': 'op-6',
        'entryId': 'entry-0',
        'setNo': 2,
        'rpe': 8.5,
      });
      expect(ack['ok'], true);
      final sets = session().workout!.exercises.first.sets;
      expect(sets.firstWhere((s) => s.setNo == 2).rpe, 8.5);
      await container.read(liveSessionProvider.notifier).sync();
      final patch = backend.requests
          .where((r) => r.key == 'PATCH /api/v1/sets/set-2')
          .single;
      expect((patch.body! as Map)['rpe'], 8.5);
    },
  );

  test('a newer version is asked again later, not kept', () async {
    final ack = await ops().apply({...log('op-5'), 'v': 2});
    expect(ack['problem'], 'unsupported');
    // Once understood, the same operation goes through.
    expect((await ops().apply(log('op-5')))['ok'], true);
  });

  test('the watch is sent the session in WorkoutView names', () {
    final item = watchSessionItem(
      session(),
      effortScale: EffortScale.rir,
      buzz: const RestBuzzSettings(pattern: RestBuzz.long),
    );
    expect(item['v'], 1);
    final s = item['session']! as Map<String, Object?>;
    expect(s['id'], workoutId);
    expect(s['effortScale'], 'rir');
    // A session that burns energy is recorded on the watch (FR-WATCH-08).
    expect(s['burns'], true);
    expect(s['at'], {'exercise': 0, 'setNo': 3});
    final bench = (s['exercises']! as List).first as Map<String, Object?>;
    expect(bench['id'], 'entry-0');
    final set3 = (bench['sets']! as List)[2] as Map<String, Object?>;
    expect(set3['setNo'], 3);
    expect(set3['done'], false);
    expect((set3['suggestion']! as Map)['reps'], 6);
    expect((item['settings']! as Map)['restPattern'], RestBuzz.long.timings);
  });

  test('the watch is offered what can be started only while nothing runs', () {
    final start = watchStartList(
      next: NextSession.fromJson(
        apiJson(
          'NextSession',
          apiJson('NextSession', {
            'sessionTemplateId': pushTemplateId,
            'name': 'Push',
            'weekNo': 3,
            'exercises': 5,
            'sets': 18,
            'volumeToBeat': 5202.2,
            'blockComplete': false,
          }),
        ),
      ),
      grid: BlockGrid.fromJson(
        apiJson(
          'BlockGrid',
          apiJson('BlockGrid', {
            'sessions': [
              {'sessionTemplateId': pushTemplateId, 'name': 'Push'},
              {'sessionTemplateId': 'pull-1', 'name': 'Pull'},
            ],
          }),
        ),
      ),
      categories: [
        SessionCategoryView.fromJson(
          apiJson(
            'SessionCategoryView',
            apiJson('SessionCategoryView', {
              'id': 'cat-1',
              'name': 'Made-up training',
              'types': [
                {
                  'id': 'type-lift',
                  'name': 'Lifting',
                  'setRecords': ['weight', 'reps'],
                },
                {
                  'id': 'type-move',
                  'name': 'Moving about',
                  'setRecords': ['time'],
                },
                {
                  'id': 'type-far',
                  'name': 'Going far',
                  'setRecords': ['distance', 'time'],
                },
                {
                  'id': 'type-old',
                  'name': 'Old',
                  'setRecords': ['time'],
                  'archived': true,
                },
              ],
            }),
          ),
        ),
        // A category with no programme isn't offered on the watch.
        SessionCategoryView.fromJson(
          apiJson(
            'SessionCategoryView',
            apiJson('SessionCategoryView', {
              'id': 'cat-2',
              'name': 'Practice',
              'types': [
                {
                  'id': 'type-1',
                  'name': 'Scales',
                  'setRecords': ['time'],
                },
              ],
            }),
          ),
        ),
      ],
      quickName: 'Workout',
    );
    expect(start['next'], containsPair('volumeToBeat', 5202.2));
    expect((start['sessions']! as List).map((s) => (s as Map)['name']), [
      'Push',
      'Pull',
    ]);
    // Only workouts: not the weights type (the next session and Quick
    // workout start it), not one recording a distance, nothing outside a
    // category that runs a programme.
    expect(start['types'], [
      {'ref': 'type-move', 'name': 'Moving about'},
    ]);
    final running = watchSessionItem(
      session(),
      effortScale: EffortScale.rpe,
      buzz: const RestBuzzSettings(pattern: RestBuzz.long),
      start: start,
    );
    expect(running.containsKey('start'), false);
  });

  test('starting from the watch while a session runs starts nothing', () async {
    final ack = await ops().apply({
      'v': 1,
      'op': 'start',
      'id': 'op-s1',
      'workoutId': 'watch-made',
      'from': 'quick',
    });
    expect(ack['problem'], 'running');
    // The one already running, asked again, is fine.
    final again = await ops().apply({
      'v': 1,
      'op': 'start',
      'id': 'op-s2',
      'workoutId': workoutId,
      'from': 'quick',
    });
    expect(again['ok'], true);
  });

  test('the next session starts from the watch with the watch\'s id', () async {
    final fresh = FakeBackend()..serveTraining();
    final store = await phoneStorage();
    final phone = ProviderContainer(
      overrides: [
        ...fakeOverrides(
          store: store,
          backend: fresh,
          deviceAuth: FakeDeviceAuth(),
        ),
        clockProvider.overrideWithValue(() => DateTime.utc(2026, 11, 29, 8)),
      ],
    );
    addTearDown(phone.dispose);
    const made = '7c000000-0000-4000-8000-000000000009';
    final ack = await phone.read(watchOpsTestProvider).apply({
      'v': 1,
      'op': 'start',
      'id': 'op-s3',
      'workoutId': made,
      'from': 'next',
      'ref': pushTemplateId,
      'weekNo': 3,
    });
    expect(ack['ok'], true);
    final body =
        fresh.requests
                .where((r) => r.key == 'POST /api/v1/workouts')
                .single
                .body!
            as Map<Object?, Object?>;
    expect(body['id'], made);
    expect(body['sessionTemplateId'], pushTemplateId);
    expect(body['weekNo'], 3);
    expect(phone.read(liveSessionProvider).workout, isNotNull);
  });

  test('a start the watch sends again while the first is in hand starts '
      'one session', () async {
    final fresh = FakeBackend()..serveTraining();
    final store = await phoneStorage();
    final phone = ProviderContainer(
      overrides: [
        ...fakeOverrides(
          store: store,
          backend: fresh,
          deviceAuth: FakeDeviceAuth(),
        ),
        clockProvider.overrideWithValue(() => DateTime.utc(2026, 11, 29, 8)),
      ],
    );
    addTearDown(phone.dispose);
    const op = {
      'v': 1,
      'op': 'start',
      'id': 'op-s4',
      'workoutId': '7c000000-0000-4000-8000-000000000010',
      'from': 'quick',
    };
    final link = phone.read(watchOpsTestProvider);
    final answers = await Future.wait([link.apply(op), link.apply(op)]);
    expect(answers[0]['ok'], true);
    expect(answers[1], answers[0]);
    expect(
      fresh.requests.where((r) => r.key == 'POST /api/v1/workouts'),
      hasLength(1),
    );
  });

  test('Settings → Watch goes to the watch with the session', () {
    final item = watchSessionItem(
      session(),
      effortScale: EffortScale.rpe,
      buzz: const RestBuzzSettings(vibrate: false),
      settings: const WatchSettings(heartRate: false, askEffort: true),
    );
    expect(item['settings'], {
      'buzzOnWatch': true,
      'heartRate': false,
      'askEffort': true,
      'keepScreenOn': false,
      // The phone's buzz off still leaves the watch one to play.
      'restPattern': RestBuzz.twin.timings,
    });
  });

  test('once the watch is used for the session, it buzzes and the phone '
      'stays quiet', () async {
    const buzz = RestBuzzSettings(pattern: RestBuzz.long);
    RestBuzz? phone({bool buzzOnWatch = true, bool linkOn = true}) =>
        phoneRestBuzz(
          buzz: buzz,
          watch: WatchSettings(buzzOnWatch: buzzOnWatch),
          linkOn: linkOn,
          watchInUse: container.read(watchInUseProvider),
          workoutId: workoutId,
        );
    // Logging on the phone only: the phone buzzes.
    expect(phone(), RestBuzz.long);

    await ops().apply(log('op-1'));
    expect(container.read(watchInUseProvider), workoutId);
    expect(phone(), isNull);
    expect(phone(buzzOnWatch: false), RestBuzz.long);
    expect(phone(linkOn: false), RestBuzz.long);
  });
}
