import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/training_op.dart';
import 'package:relentless/features/train/training_outbox.dart';

import '../../helpers/app_harness.dart';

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
}
