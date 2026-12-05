import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_problem.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/training_op.dart';
import 'package:relentless/features/train/training_outbox.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// The changes a live session still has to send (FR-TRN-15).
void main() {
  TrainingOp notes(String text) =>
      TrainingOp.updateWorkout('w1', UpdateWorkoutRequest(notes: text));

  test('changes wait in the order they were made, across a restart', () async {
    final store = await phoneStorage();
    final outbox = TrainingOutbox(store);

    expect(outbox.add(notes('first')), 1);
    expect(outbox.add(TrainingOp.discard('w2')), 2);

    final again = TrainingOutbox(store).read();
    expect(again.map((op) => op.path), [
      '/api/v1/workouts/w1',
      '/api/v1/workouts/w2',
    ]);
    expect(again.first.body, {'notes': 'first'});
  });

  test('a change to the same thing replaces the one still waiting', () async {
    final outbox = TrainingOutbox(await phoneStorage());

    outbox.add(notes('first'));
    expect(outbox.replaceOrAdd(notes('second'), sending: false), 1);
    expect(outbox.read().single.body, {'notes': 'second'});
  });

  test(
    'the one already on its way is not replaced, but a later one is',
    () async {
      final outbox = TrainingOutbox(await phoneStorage());

      outbox.add(notes('on its way'));
      expect(outbox.replaceOrAdd(notes('next'), sending: true), 2);
      expect(outbox.replaceOrAdd(notes('latest'), sending: true), 2);
      expect(outbox.read().map((op) => op.body?['notes']), [
        'on its way',
        'latest',
      ]);
    },
  );

  test('clearing leaves nothing to send', () async {
    final store = await phoneStorage();
    final outbox = TrainingOutbox(store)..add(notes('x'));

    outbox.clear();
    await Future<void>.delayed(Duration.zero);

    expect(TrainingOutbox(store).read(), isEmpty);
  });

  group('sending, by the rule every queue shares (D80)', () {
    late FakeBackend backend;
    late Dio dio;
    late TrainingOutbox outbox;
    late List<ApiProblem> refused;

    setUp(() async {
      backend = FakeBackend();
      dio = Dio(BaseOptions(headers: {'Authorization': 'Bearer test'}))
        ..httpClientAdapter = backend;
      outbox = TrainingOutbox(await phoneStorage());
      refused = [];
      outbox
        ..add(notes('first'))
        ..add(TrainingOp.updateWorkout('w2', UpdateWorkoutRequest(notes: 'x')));
      backend.handlers['PATCH /api/v1/workouts/w2'] = (_) =>
          FakeBackend.json(200, {'id': 'w2'});
    });

    Future<OutboxRun> send() =>
        outbox.send(dio, sent: (_) {}, refused: refused.add);

    test('trouble on the server keeps the change, and everything after it, '
        'to go again', () async {
      backend.handlers['PATCH /api/v1/workouts/w1'] = (_) =>
          FakeBackend.problem(503, 'Starting up.');

      final run = await send();

      expect(run.waitingWith, 2);
      expect(run.offline, isFalse);
      expect(refused, isEmpty);
      expect(outbox.read(), hasLength(2));
      expect(backend.sentTo('PATCH /api/v1/workouts/w2'), isEmpty);
    });

    test('a change to something gone is let go quietly, and the session is '
        'read again', () async {
      backend.handlers['PATCH /api/v1/workouts/w1'] = (_) =>
          FakeBackend.problem(404, 'No such session.');

      final run = await send();

      expect(run.waitingWith, isNull);
      expect(run.reload, isTrue);
      expect(refused, isEmpty);
      expect(outbox.read(), isEmpty);
      expect(backend.sentTo('PATCH /api/v1/workouts/w2'), hasLength(1));
    });

    test('a clash with a change made elsewhere says so once, and the session '
        'is read again', () async {
      backend.handlers['PATCH /api/v1/workouts/w1'] = (_) =>
          FakeBackend.problem(409, 'That set is already logged.');

      final run = await send();

      expect(run.reload, isTrue);
      expect(refused, [ApiProblem.changedElsewhere]);
      expect(outbox.read(), isEmpty);
    });

    test('a change turned down for good says why, and the rest go', () async {
      backend.handlers['PATCH /api/v1/workouts/w1'] = (_) =>
          FakeBackend.problem(422, 'Notes are too long.');

      final run = await send();

      expect(run.reload, isTrue);
      expect(refused.single.detail, 'Notes are too long.');
      expect(outbox.read(), isEmpty);
      expect(backend.sentTo('PATCH /api/v1/workouts/w2'), hasLength(1));
    });
  });

  test('a change to a set goes as made from the version last seen, and the '
      'next one from the version the answer gave (FR-SYNC-05)', () async {
    final backend = FakeBackend();
    final dio = Dio(BaseOptions(headers: {'Authorization': 'Bearer test'}))
      ..httpClientAdapter = backend;
    final outbox = TrainingOutbox(await phoneStorage())
      ..add(TrainingOp.updateSet('s1', UpdateSetRequest(reps: 9)))
      ..add(TrainingOp.updateSet('s1', UpdateSetRequest(rpe: 8)))
      ..add(TrainingOp.updateSet('s2', UpdateSetRequest(reps: 5)));
    var version = 4;
    backend.handlers['PATCH /api/v1/sets/s1'] = (_) => FakeBackend.json(200, {
      'exercises': [
        {
          'sets': [
            {'id': 's1', 'version': ++version},
          ],
        },
      ],
    });
    backend.handlers['PATCH /api/v1/sets/s2'] = (_) =>
        FakeBackend.json(200, {'exercises': <Object>[]});

    await outbox.send(
      dio,
      sent: (_) {},
      refused: (_) {},
      versions: setVersions({
        'exercises': [
          {
            'sets': [
              {'id': 's1', 'version': 4},
              {'id': null, 'version': null},
            ],
          },
        ],
      }),
    );

    final sent = backend.sentTo('PATCH /api/v1/sets/s1');
    expect([for (final r in sent) (r.body! as Map)['expectedVersion']], [4, 5]);
    // A set the phone knows no version of goes without one.
    expect(
      (backend.sentTo('PATCH /api/v1/sets/s2').single.body! as Map).containsKey(
        'expectedVersion',
      ),
      isFalse,
    );
  });
}
