import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/set_flow.dart';

/// Moving between sets and exercises in a live session (FR-TRN-08).
void main() {
  ExerciseView exercise(String id, List<bool> done, {bool superset = false}) =>
      ExerciseView.fromJson(
        apiJson(
          'ExerciseView',
          apiJson('ExerciseView', {
            'id': id,
            'supersetWithNext': superset,
            'sets': [
              for (final (i, d) in done.indexed) {'setNo': i + 1, 'done': d},
            ],
          }),
        ),
      );

  test('after a set, the next one left after it, then the next exercise', () {
    final exercises = [
      // Set 2 of A was skipped.
      exercise('a', [true, false, true, false]),
      exercise('b', [false, false]),
      exercise('c', [false, false]),
    ];
    // Set 3 of A done: on to set 4, not back to the skipped set 2.
    expect(SetFlow.afterLogging(exercises, 0, 3), (exercise: 0, setNo: 4));
    // A's last set done with set 2 still left: back to it.
    exercises[0] = exercise('a', [true, false, true, true]);
    expect(SetFlow.afterLogging(exercises, 0, 4), (exercise: 0, setNo: 2));
    // A done: on to B, the next exercise.
    exercises[0] = exercise('a', [true, true, true, true]);
    expect(SetFlow.afterLogging(exercises, 0, 2), (exercise: 1, setNo: 1));
  });

  test('finishing an exercise goes forward, not back to an earlier one', () {
    final exercises = [
      // A has a set left over; B is being finished.
      exercise('a', [true, false]),
      exercise('b', [true, true]),
      exercise('c', [false, false]),
    ];
    expect(SetFlow.afterLogging(exercises, 1, 2), (exercise: 2, setNo: 1));
    // With C done too, round to A's set left.
    exercises[2] = exercise('c', [true, true]);
    expect(SetFlow.afterLogging(exercises, 2, 2), (exercise: 0, setNo: 2));
    // Nothing left.
    exercises[0] = exercise('a', [true, true]);
    expect(SetFlow.afterLogging(exercises, 2, 2), isNull);
  });

  test('a superset takes turns: A1, B1, A2, B2', () {
    final exercises = [
      exercise('a', [true, false, false], superset: true),
      exercise('b', [false, false, false]),
      exercise('c', [false]),
    ];
    expect(SetFlow.afterLogging(exercises, 0, 1), (exercise: 1, setNo: 1));
    exercises[1] = exercise('b', [true, false, false]);
    expect(SetFlow.afterLogging(exercises, 1, 1), (exercise: 0, setNo: 2));
    // B has fewer sets left: A carries on, then on to C.
    exercises[0] = exercise('a', [true, true, false], superset: true);
    exercises[1] = exercise('b', [true, true, true]);
    expect(SetFlow.afterLogging(exercises, 1, 3), (exercise: 0, setNo: 3));
    exercises[0] = exercise('a', [true, true, true], superset: true);
    expect(SetFlow.afterLogging(exercises, 0, 3), (exercise: 2, setNo: 1));
  });

  test('Previous and Next step through every set, across exercises', () {
    final exercises = [
      exercise('a', [true, true, true]),
      exercise('b', [true, false]),
    ];
    expect(SetFlow.step(exercises, 0, 2, 1), (exercise: 0, setNo: 3));
    expect(SetFlow.step(exercises, 0, 3, 1), (exercise: 1, setNo: 2));
    expect(SetFlow.step(exercises, 1, 1, -1), (exercise: 0, setNo: 3));
    expect(SetFlow.step(exercises, 0, 1, -1), isNull);
    expect(SetFlow.step(exercises, 1, 2, 1), isNull);
    // With nothing open on a finished exercise: back opens its last set.
    expect(SetFlow.step(exercises, 0, null, -1), (exercise: 0, setNo: 3));
    expect(SetFlow.step(exercises, 0, null, 1), (exercise: 1, setNo: 2));
  });
}
