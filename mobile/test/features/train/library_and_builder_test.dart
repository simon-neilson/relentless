import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/block_builder_screen.dart';
import 'package:relentless/features/train/exercise_library_screen.dart';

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
    },
  );

  testWidgets(
    'the block builder: sessions × weeks, 1 to 6 sets, 44 px steppers (FR-TRN-04, FR-TRN-05)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tap(find.text('Build a block'));
      await tester.settle();
      expect(find.byType(BlockBuilderScreen), findsOneWidget);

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
}
