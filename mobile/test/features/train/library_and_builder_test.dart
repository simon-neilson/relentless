import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/block_builder_screen.dart';
import 'package:relentless/features/train/exercise_library_screen.dart';
import 'package:relentless/features/train/exercise_picker.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

void main() {
  Future<FakeBackend> openTrain(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveLibrary();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Train').last);
    await tester.settle();
    return backend;
  }

  testWidgets(
    'the library lists exercises by group, with the ones to check (FR-TRN-01, FR-TRN-02)',
    (tester) async {
      await openTrain(tester);
      await tester.tap(find.text('Exercises'));
      await tester.settle();

      expect(find.byType(ExerciseLibraryScreen), findsOneWidget);
      expect(find.text('All · 2'), findsOneWidget);
      expect(find.text('Unilateral Bench Machine'), findsOneWidget);
      expect(
        find.text('Machine · Mid chest · as shown · step 10 kg'),
        findsOneWidget,
      );
      expect(
        find.text(
          '1 exercises are proposals. Check their muscles, rule and step once.',
        ),
        findsOneWidget,
      );

      await tester.tap(find.widgetWithText(ChoiceChip, 'Legs'));
      await tester.settle();
      expect(find.text('Unilateral Bench Machine'), findsNothing);
      expect(find.text('Bulgarian Split Squats (smith)'), findsOneWidget);
    },
  );

  testWidgets(
    'editing an exercise changes how its weight is counted, and asks about past sets (FR-TRN-22)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Exercises'));
      await tester.settle();
      await tester.tap(find.text('Bulgarian Split Squats (smith)'));
      await tester.settle();

      expect(find.text('Edit exercise'), findsOneWidget);
      await tester.tap(find.text('Each side, both sides'));
      await tester.pump();
      // The preview: 60 kg each side counts 120 kg.
      expect(find.text('120 kg'), findsOneWidget);
      expect(find.text('kg each side'), findsOneWidget);

      await tester.tapText('Save exercise');
      expect(find.text('Recount past sets?'), findsOneWidget);
      await tester.tap(find.text('Recount'));
      await tester.settle();

      final patch =
          backend.requests
                  .lastWhere((r) => r.key == 'PATCH /api/v1/exercises/ex-bss')
                  .body!
              as Map;
      expect(patch['weightRule'], 'EACH_SIDE');
      expect(patch['recalculatePastSets'], isTrue);
      expect(patch['reviewed'], isTrue);
      // Saved, signed in: the form closes with no error.
      expect(find.text('Something went wrong. Try again.'), findsNothing);
      expect(find.text('Edit exercise'), findsNothing);
    },
  );

  testWidgets(
    'the block builder: sessions × weeks, 1 to 6 sets, 44 px steppers (FR-TRN-04, FR-TRN-05)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();
      expect(find.byType(BlockBuilderScreen), findsOneWidget);
      await tester.tapText('Start from scratch');

      // Five weeks.
      await tester.tap(find.bySemanticsLabel('More weeks'));
      await tester.pump();
      expect(find.text('Save block · 1 sessions × 5 weeks'), findsOneWidget);

      await tester.tapText('Add exercise from library');
      await tester.tap(find.text('Unilateral Bench Machine').last);
      await tester.settle();
      expect(find.text('Sets (1–6)'), findsOneWidget);

      final more = find.bySemanticsLabel('More sets');
      expect(tester.getSize(more).width, greaterThanOrEqualTo(44));
      expect(tester.getSize(more).height, greaterThanOrEqualTo(44));
      for (var i = 0; i < 6; i++) {
        await tester.tap(more);
        await tester.pump();
      }
      // Three to start, and never more than six.
      expect(find.text('6'), findsOneWidget);

      await tester.tap(find.text('Save block · 1 sessions × 5 weeks'));
      await tester.settle();

      final saved =
          backend.requests
                  .lastWhere((r) => r.key == 'POST /api/v1/blocks')
                  .body!
              as Map;
      expect(saved['weeks'], 5);
      expect(find.text('Something went wrong. Try again.'), findsNothing);
      expect(find.byType(BlockBuilderScreen), findsNothing);
      final exercise =
          ((saved['sessions'] as List).single as Map)['exercises'] as List;
      expect(exercise.single, {
        'exerciseId': 'ex-bench',
        'sets': 6,
        'repMin': 8,
        'repMax': 12,
      });
    },
  );

  testWidgets('a duplicate can be merged into another exercise (FR-TRN-02)', (
    tester,
  ) async {
    final backend = await openTrain(tester);
    await tester.tap(find.text('Exercises'));
    await tester.settle();
    await tester.tap(find.text('Bulgarian Split Squats (smith)'));
    await tester.settle();

    await tester.tap(find.byTooltip('Merge into another'));
    await tester.settle();
    await tester.tap(find.text('Unilateral Bench Machine').last);
    await tester.settle();
    expect(find.text('Merge these exercises?'), findsOneWidget);
    await tester.tap(find.text('Merge into another').last);
    await tester.settle();

    final merge = backend.requests.lastWhere(
      (r) => r.key == 'POST /api/v1/exercises/ex-bss/merge',
    );
    expect(merge.body, {'intoId': 'ex-bench'});
  });

  testWidgets('the picker filters by muscle group and equipment (FR-TRN-06)', (
    tester,
  ) async {
    await openTrain(tester);
    await tester.tap(find.text('Build a block'));
    await tester.settle();
    await tester.tapText('Start from scratch');
    await tester.tapText('Add exercise from library');

    expect(find.text('Unilateral Bench Machine'), findsOneWidget);
    expect(find.text('Bulgarian Split Squats (smith)'), findsOneWidget);
    // Smith is further along the equipment row.
    await tester.ensureVisible(find.widgetWithText(FilterChip, 'Smith'));
    await tester.pump();
    await tester.tap(find.widgetWithText(FilterChip, 'Smith'));
    await tester.pump();
    expect(find.text('Unilateral Bench Machine'), findsNothing);
    expect(find.text('Bulgarian Split Squats (smith)'), findsOneWidget);
    await tester.tap(find.widgetWithText(FilterChip, 'Chest'));
    await tester.pump();
    expect(find.text('No exercises match.'), findsOneWidget);
  });

  testWidgets(
    'a new block starts from a split, named after it and ready to edit (FR-TRN-23)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();

      expect(find.text('Push/Pull/Legs'), findsOneWidget);
      expect(find.text('3 sessions · Push, Pull, Legs'), findsOneWidget);
      await tester.tap(find.text('Push/Pull/Legs'));
      await tester.settle();

      final name = tester.widget<TextField>(
        find.widgetWithText(TextField, 'Block name'),
      );
      expect(name.controller!.text, 'Push/Pull/Legs');
      expect(find.widgetWithText(ChoiceChip, 'Legs'), findsOneWidget);
      expect(find.text('Unilateral Bench Machine'), findsOneWidget);
      expect(find.text('Save block · 3 sessions × 4 weeks'), findsOneWidget);

      await tester.tap(find.text('Save block · 3 sessions × 4 weeks'));
      await tester.settle();
      final saved =
          backend.requests
                  .lastWhere((r) => r.key == 'POST /api/v1/blocks')
                  .body!
              as Map;
      expect(saved['name'], 'Push/Pull/Legs');
      final push = (saved['sessions'] as List).first as Map;
      expect(push['name'], 'Push');
      expect((push['exercises'] as List).single, {
        'exerciseId': 'ex-bench',
        'sets': 4,
        'repMin': 6,
        'repMax': 10,
        'restSeconds': 180,
      });
    },
  );

  testWidgets(
    'a block from scratch is named after its sessions until you name it',
    (tester) async {
      await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();
      await tester.tapText('Start from scratch');

      await tester.tap(find.text('Session 1: rename, duplicate or remove'));
      await tester.settle();
      await tester.tap(find.text('Rename this session'));
      await tester.settle();
      await tester.enterText(find.byType(TextField).last, 'Push');
      await tester.tap(find.text('Use'));
      await tester.settle();

      final name = tester.widget<TextField>(
        find.widgetWithText(TextField, 'Block name'),
      );
      expect(name.controller!.text, 'Push');
    },
  );

  testWidgets(
    'the picker groups your library and the starter one by muscle group (FR-TRN-02, FR-TRN-06)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();
      await tester.tapText('Start from scratch');
      await tester.tapText('Add exercise from library');

      expect(find.text('CHEST'), findsOneWidget);
      expect(find.text('LEGS'), findsOneWidget);
      expect(find.text('Dumbbell Lateral Raise'), findsOneWidget);

      await tester.tap(find.text('Dumbbell Lateral Raise'));
      await tester.settle();
      expect(
        backend.requests.any(
          (r) => r.key == 'POST /api/v1/exercises/catalog/lateral_raise',
        ),
        isTrue,
      );
      expect(find.byType(ExercisePicker), findsNothing);
      expect(find.text('Dumbbell Lateral Raise'), findsOneWidget);
    },
  );

  testWidgets(
    'when a search finds nothing, the exercise can be added there (FR-TRN-06)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();
      await tester.tapText('Start from scratch');
      await tester.tapText('Add exercise from library');

      await tester.enterText(
        find.descendant(
          of: find.byType(ExercisePicker),
          matching: find.byType(TextField),
        ),
        'Belt Squat',
      );
      await tester.pump();
      expect(find.text('No exercises match.'), findsOneWidget);
      await tester.tapText('Add “Belt Squat” as a new exercise');

      expect(find.text('New exercise'), findsOneWidget);
      await tester.tapText('Save exercise');

      final created =
          backend.requests
                  .lastWhere((r) => r.key == 'POST /api/v1/exercises')
                  .body!
              as Map;
      expect(created['name'], 'Belt Squat');
      // Saved, signed in: the form closes with no error (it used to go out
      // without the access token, and the server refused it).
      expect(find.text('Something went wrong. Try again.'), findsNothing);
      expect(find.text('New exercise'), findsNothing);
      expect(find.byType(ExercisePicker), findsNothing);
      expect(find.text('Belt Squat'), findsOneWidget);
    },
  );

  testWidgets(
    'in the block builder, an exercise can be copied as a new one, with its muscles and settings (FR-TRN-01)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();
      await tester.tapText('Start from scratch');
      await tester.tapText('Add exercise from library');
      await tester.tap(find.text('Unilateral Bench Machine').last);
      await tester.settle();

      await tester.tapText('Copy as new exercise');
      expect(find.text('New exercise'), findsOneWidget);
      expect(
        find.text(
          'A copy of Unilateral Bench Machine, with its muscles and '
          'settings. Give it its own name.',
        ),
        findsOneWidget,
      );
      await tester.enterText(
        find.widgetWithText(TextField, 'Unilateral Bench Machine'),
        'Unilateral Chest Press',
      );
      await tester.tapText('Save exercise');

      final created =
          backend.requests
                  .lastWhere((r) => r.key == 'POST /api/v1/exercises')
                  .body!
              as Map;
      expect(created['name'], 'Unilateral Chest Press');
      expect(created['equipment'], 'MACHINE');
      expect(created['weightRule'], 'AS_SHOWN');
      expect(created['weightStep'], 10);
      expect(created['muscles'], [
        {'muscleId': 'm-chest', 'role': 'PRIMARY'},
      ]);
      expect(find.text('New exercise'), findsNothing);
      // The copy takes the original's place in the session.
      expect(find.text('Unilateral Chest Press'), findsOneWidget);
      expect(find.text('Unilateral Bench Machine'), findsNothing);

      await tester.tap(find.text('Save block · 1 sessions × 4 weeks'));
      await tester.settle();
      final saved =
          backend.requests
                  .lastWhere((r) => r.key == 'POST /api/v1/blocks')
                  .body!
              as Map;
      final exercise =
          ((saved['sessions'] as List).single as Map)['exercises'] as List;
      expect((exercise.single as Map)['exerciseId'], 'ex-new');
    },
  );
}
