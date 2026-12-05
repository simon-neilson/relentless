import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/training_op.dart';

/// The offline queue's changes, as stored on the phone (FR-TRN-15).
void main() {
  test('an op is stored with its format and comes back the same', () {
    final op = TrainingOp.logSet(
      'w-1',
      LogSetRequest(
        id: 's-1',
        workoutExerciseId: 'e-1',
        setNo: 2,
        kind: LogSetRequestKind.working,
        loadEntered: 60,
        unit: LogSetRequestUnit.kg,
        reps: 8,
        completedAt: DateTime.utc(2026, 11, 28, 9),
      ),
    );

    final json = jsonDecode(jsonEncode(op.toJson())) as Map<String, Object?>;
    expect(json['format'], TrainingOp.format);
    final back = TrainingOp.fromJson(json);
    expect(back.method, 'POST');
    expect(back.path, '/api/v1/workouts/w-1/sets');
    expect(back.body, {
      'completedAt': '2026-11-28T09:00:00.000Z',
      'id': 's-1',
      'kind': 'WORKING',
      'loadEntered': 60,
      'reps': 8,
      'setNo': 2,
      'unit': 'KG',
      'workoutExerciseId': 'e-1',
    });
  });

  test('an op queued before ops had a format still goes', () {
    final op = TrainingOp.fromJson({
      'method': 'POST',
      'path': '/api/v1/workouts/w-1/finish',
      'body': {'endedAt': '2026-11-28T10:00:00.000Z'},
    });

    expect(op.finishes, 'w-1');
    expect(op.body, {'endedAt': '2026-11-28T10:00:00.000Z'});
  });

  test('a later change to the same thing replaces one still waiting', () {
    final first = TrainingOp.updateSet(
      's-1',
      const UpdateSetRequest(restSecondsActual: 90),
    );
    final second = TrainingOp.updateSet(
      's-1',
      const UpdateSetRequest(restSecondsActual: 105),
    );
    final other = TrainingOp.updateSet('s-1', const UpdateSetRequest(rpe: 8));

    expect(second.sameChangeAs(first), isTrue);
    expect(other.sameChangeAs(first), isFalse);
  });
}
