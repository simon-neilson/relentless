import 'dart:convert';

import '../../helpers/api_spec.dart';

import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/beat_last_time.dart';
import 'package:relentless/features/train/overview_math.dart';
import 'package:relentless/features/train/set_flow.dart';
import 'package:relentless/features/train/set_plans.dart';

/// The set-flow rules against the cases the watch's copy of them is tested
/// against too, so the two can't drift apart (FR-WATCH-09, SPEC §8.9).
void main() {
  List<Map<String, Object?>> cases(String file) {
    final json = jsonDecode(
      File('test/fixtures/set_flow/$file').readAsStringSync(),
    ) as Map<String, Object?>;
    return (json['cases']! as List).cast<Map<String, Object?>>();
  }

  Map<String, Object?>? place(SetPlace? p) =>
      p == null ? null : {'exercise': p.exercise, 'setNo': p.setNo};

  group('moving on (FR-TRN-08)', () {
    for (final c in cases('moving_on.json')) {
      test(c['name']! as String, () {
        final exercises = [
          for (final e
              in (c['exercises']! as List).cast<Map<String, Object?>>())
            ExerciseView.fromJson(apiJson('ExerciseView', e)),
        ];
        final SetPlace? got;
        if (c['afterLogging'] case final Map<String, Object?> at) {
          got = SetFlow.afterLogging(
            exercises,
            at['exercise']! as int,
            at['setNo']! as int,
          );
        } else {
          final step = c['step']! as Map<String, Object?>;
          got = SetFlow.step(
            exercises,
            step['exercise']! as int,
            step['setNo'] as int?,
            step['by']! as int,
          );
        }
        expect(place(got), c['expect']);
      });
    }
  });

  group('rests (FR-TRN-27)', () {
    for (final c in cases('rests.json')) {
      test(c['name']! as String, () {
        final exercise =
            jsonDecode(jsonEncode(c['exercise'])) as Map<String, Object?>;
        OverviewMath.cascadeRests(exercise);
        expect([
          for (final s
              in (exercise['sets']! as List).cast<Map<String, Object?>>())
            s['restSeconds'],
        ], c['expect']);
        if (c['expectOff'] case final off?) {
          expect([
            for (final s
                in (exercise['sets']! as List).cast<Map<String, Object?>>())
              s['restOff'],
          ], off);
        }
      });
    }
  });

  group('changes carried forward (FR-TRN-08)', () {
    for (final c in cases('carry_forward.json')) {
      test(c['name']! as String, () {
        final exercise = c['exercise']! as Map<String, Object?>;
        final plans = SetPlans.fromJson({
          exercise['id']! as String: c['plans'],
        });
        final plan = plans.effective(exercise, c['setNo']! as int);
        expect(plan?.toJson(), c['expect']);
      });
    }
  });

  group('reps to beat last time (FR-TRN-30)', () {
    for (final c in cases('beat_last_time.json')) {
      test(c['name']! as String, () {
        final exercise = ExerciseView.fromJson(
          apiJson(
            'ExerciseView',
            apiJson('ExerciseView', c['exercise']! as Map<String, Object?>),
          ),
        );
        final beat = BeatLastTime.forSet(
          exercise: exercise,
          set: exercise.sets.firstWhere((s) => s.setNo == c['setNo']),
          counted: c['counted'] as num?,
          kind: c['kind']! as String,
        );
        expect(switch (beat) {
          null => null,
          BeatWith(:final reps) => {'reps': reps},
          BeatAlready() => {'already': true},
        }, c['expect']);
      });
    }
  });
}
