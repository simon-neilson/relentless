import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/train/block_plan.dart';

void main() {
  test('"Rest after each set" is kept, and sent only when off (FR-TRN-05)', () {
    final saved = PlannedExercise.saved(
      TemplateExerciseItem(
        notes: '',
        ord: 0,
        supersetWithNext: false,
        weightRule: TemplateExerciseItemWeightRule.asShown,
        weightStep: 0,
        weightUnit: TemplateExerciseItemWeightUnit.kg,
        id: 't1',
        exerciseId: 'e1',
        exerciseName: 'Press',
        sets: 3,
        repMin: 8,
        repMax: 12,
        restSeconds: 90,
        restIsDefault: true,
        restAfter: false,
      ),
      null,
    );
    expect(saved.restAfter, isFalse);
    expect(saved.toJson()['restAfter'], isFalse);
    expect(saved.copy().restAfter, isFalse);

    saved.restAfter = true;
    expect(saved.toJson().containsKey('restAfter'), isFalse);
  });
}
