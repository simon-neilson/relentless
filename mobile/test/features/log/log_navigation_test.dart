import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/log/conversation.dart';
import 'package:relentless/features/log/log_navigation.dart';
import 'package:relentless/features/train/exercise_screen.dart';

void main() {
  CoachNavigation to(String screen, [Map<String, String> params = const {}]) =>
      CoachNavigation(screen: screen, params: params);

  test("the coach's exercise_history opens the exercise's page", () {
    expect(
      coachScreenRoute(to('exercise_history', {'exercise': 'Bench press'})),
      '/training/exercises/Bench%20press',
    );
    expect(coachScreenRoute(to('exercise_history')), '/training/exercises');
    expect(coachScreenRoute(to('usage')), '/profile/usage');
    expect(coachScreenRoute(to('nowhere')), isNull);
  });

  test('the exercise page finds the exercise by id, name or alias', () {
    final all = [
      const ExerciseItem(
        defaultRestSeconds: 0,
        equipment: ExerciseItemEquipment.machine,
        muscles: [],
        notes: '',
        records: [],
        reviewed: false,
        weightRule: ExerciseItemWeightRule.asShown,
        weightStep: 0,
        weightUnit: ExerciseItemWeightUnit.kg,
        id: 'a',
        name: 'Incline smith press',
        aliases: ['ISP'],
      ),
      const ExerciseItem(
        aliases: [],
        defaultRestSeconds: 0,
        equipment: ExerciseItemEquipment.machine,
        muscles: [],
        notes: '',
        records: [],
        reviewed: false,
        weightRule: ExerciseItemWeightRule.asShown,
        weightStep: 0,
        weightUnit: ExerciseItemWeightUnit.kg,
        id: 'b',
        name: 'Bench press',
      ),
    ];

    expect(matching(all, 'b')?.name, 'Bench press');
    expect(matching(all, 'bench PRESS')?.id, 'b');
    expect(matching(all, 'isp')?.id, 'a');
    expect(matching(all, 'deadlift'), isNull);
    expect(matching(all, null), isNull);
  });
}
