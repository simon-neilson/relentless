import 'package:flutter_test/flutter_test.dart';

import '../../helpers/api_spec.dart';

import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/beat_last_time.dart';
import 'package:relentless/features/train/overview_math.dart';

import '../../helpers/fake_training.dart';

void main() {
  // Bench in the Push fixture: last time 2,163.2 kg over four sets; today
  // sets 1 and 2 are done (1,403 kg), sets 3 and 4 still to do.
  Map<String, Object?> benchAfterSet3({num load = 78.2, int reps = 6}) =>
      OverviewMath.logSet(
        pushWeek3(),
        entryId: 'entry-0',
        setNo: 3,
        setId: 'set-3',
        entered: load,
        reps: reps,
        kind: 'WORKING',
        at: DateTime.utc(2026, 11, 29, 7, 30),
      );

  ExerciseView bench(Map<String, Object?> view) => ExerciseView.fromJson(
    apiJson(
      'ExerciseView',
      apiJson(
        'ExerciseView',
        ((view['exercises']! as List).first as Map).cast<String, Object?>(),
      ),
    ),
  );

  BeatLastTime? lastSet(
    ExerciseView exercise, {
    num? counted = 68.2,
    String kind = 'WORKING',
    int setNo = 4,
  }) => BeatLastTime.forSet(
    exercise: exercise,
    set: exercise.sets.firstWhere((s) => s.setNo == setNo),
    counted: counted,
    kind: kind,
  );

  group('reps to beat last time (FR-TRN-30)', () {
    test('the last set needs the fewest reps that pass last time', () {
      // 2,163.2 − 1,872.2 = 291 kg to pass; 4 × 68.2 = 272.8 isn't enough.
      final beat = lastSet(bench(benchAfterSet3()));
      expect(beat, isA<BeatWith>());
      expect((beat! as BeatWith).reps, 5);
      expect((beat as BeatWith).previous, 2163.2);
    });

    test('a heavier weight needs fewer reps', () {
      final beat = lastSet(bench(benchAfterSet3()), counted: 78.2);
      expect((beat! as BeatWith).reps, 4);
    });

    test('matching last time exactly is not beating it', () {
      // 291 kg at 72.75 kg is exactly 4 reps, which only ties.
      final beat = lastSet(bench(benchAfterSet3()), counted: 72.75);
      expect((beat! as BeatWith).reps, 5);
    });

    test('says so when today has already passed last time', () {
      final beat = lastSet(bench(benchAfterSet3(load: 200, reps: 6)));
      expect(beat, isA<BeatAlready>());
    });

    test('shows nothing until every other set is done', () {
      final exercise = bench(pushWeek3());
      expect(lastSet(exercise, setNo: 3), isNull);
      expect(lastSet(exercise, setNo: 4), isNull);
    });

    test('shows nothing on a warm-up or without a counted load', () {
      final exercise = bench(benchAfterSet3());
      expect(lastSet(exercise, kind: 'WARMUP'), isNull);
      expect(lastSet(exercise, counted: null), isNull);
      expect(lastSet(exercise, counted: 0), isNull);
    });

    test('shows nothing for an exercise never done before', () {
      final view = benchAfterSet3();
      ((view['exercises']! as List).first as Map)['previousVolume'] = null;
      expect(lastSet(bench(view)), isNull);
    });
  });
}
