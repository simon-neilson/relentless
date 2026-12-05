import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/set_feedback.dart';

/// How a set, and a finished exercise, went against last time. Made-up
/// figures.
void main() {
  Map<String, Object?> row(
    int n,
    (num, int)? done,
    (num, int)? last, {
    String kind = 'WORKING',
  }) => {
    'setNo': n,
    'done': done != null,
    'kind': done == null ? null : kind,
    'loadEntered': done?.$1,
    'loadCounted': done?.$1,
    'reps': done?.$2,
    'last': last == null
        ? null
        : {
            'setNo': n,
            'loadEntered': last.$1,
            'loadCounted': last.$1,
            'reps': last.$2,
          },
  };

  ExerciseView exercise(
    List<Map<String, Object?>> sets, {
    num? volume,
    num? previous,
  }) => ExerciseView.fromJson(
    apiJson(
      'ExerciseView',
      apiJson('ExerciseView', {
        'id': 'e',
        'sets': sets,
        'volume': ?volume,
        'previousVolume': ?previous,
      }),
    ),
  );

  test('a set against the same set last time, by volume', () {
    final e = exercise([
      row(1, (60, 10), (60, 8)),
      row(2, (60, 7), (60, 8)),
      row(3, (40, 12), null),
      row(4, (20, 10), (20, 10), kind: 'WARMUP'),
      row(5, null, (60, 8)),
    ]);
    final up = SetFeedback.of(e, 1)!;
    expect((up.change, up.percent, up.up), (120, 25.0, true));
    final down = SetFeedback.of(e, 2)!;
    expect((down.change, down.percent, down.up), (-60, -12.5, false));
    final first = SetFeedback.of(e, 3)!;
    expect((first.hasLast, first.change), (false, null));
    // Warm-ups don't count, and a set not done has nothing to say.
    expect(SetFeedback.of(e, 4), isNull);
    expect(SetFeedback.of(e, 5), isNull);
  });

  test('a finished exercise against last time, in %', () {
    final done = [row(1, (60, 10), null), row(2, (60, 10), null)];
    expect(
      SetFeedback.exercisePercent(exercise(done, volume: 1200, previous: 1000)),
      20.0,
    );
    // Not until every set is done, and not with no last time.
    expect(
      SetFeedback.exercisePercent(
        exercise([...done, row(3, null, null)], volume: 1200, previous: 1000),
      ),
      isNull,
    );
    expect(SetFeedback.exercisePercent(exercise(done, volume: 1200)), isNull);
  });
}
