import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/block_builder_screen.dart';
import 'package:relentless/features/train/exercise_library_screen.dart';
import 'package:relentless/features/train/exercise_picker.dart';
import 'package:relentless/features/train/exercise_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

void main() {
  Future<FakeBackend> openTrain(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveLibrary();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    return backend;
  }

  testWidgets(
    'the library lists exercises with their history, most recent first, by muscle or A–Z (FR-TRN-01, FR-TRN-02, FR-TRN-47)',
    (tester) async {
      await openTrain(tester);
      await tester.tapText('Exercises');
      await tester.settle();

      expect(find.byType(ExerciseLibraryScreen), findsOneWidget);
      expect(find.text('All · 2'), findsOneWidget);
      // Recent first: the one done lately, then the one not done yet.
      expect(find.text('DONE LATELY'), findsOneWidget);
      expect(find.text('Unilateral Bench Machine'), findsOneWidget);
      expect(find.text('22 Nov · best 98.2 × 7 · 2 sessions'), findsOneWidget);
      expect(find.text('Machine · Mid chest'), findsOneWidget);
      expect(
        tester.getTopLeft(find.text('Unilateral Bench Machine')).dy,
        lessThan(
          tester.getTopLeft(find.text('Bulgarian Split Squats (smith)')).dy,
        ),
      );
      expect(find.text('Not done yet'), findsOneWidget);
      expect(
        find.text(
          '1 exercises are proposals. Check their muscles, rule and step once.',
        ),
        findsOneWidget,
      );

      await tester.tap(find.text('By muscle'));
      await tester.settle();
      expect(find.text('DONE LATELY'), findsNothing);

      await tester.tap(find.widgetWithText(ChoiceChip, 'Legs'));
      await tester.settle();
      expect(find.text('Unilateral Bench Machine'), findsNothing);
      expect(find.text('Bulgarian Split Squats (smith)'), findsOneWidget);
    },
  );

  testWidgets(
    'exercises that look like the same one are compared side by side, merged with Undo, or marked not the same (FR-TRN-02)',
    (tester) async {
      final backend = await openTrain(tester);
      backend.handlers['GET /api/v1/exercises/duplicates'] = (_) =>
          FakeBackend.json(200, {
            'groups': [
              {
                'exercises': [
                  {'id': 'ex-bss', 'name': 'Bulgarian Split Squats (smith)'},
                  {'id': 'ex-bench', 'name': 'Unilateral Bench Machine'},
                ],
              },
            ],
          });
      backend.handlers['POST /api/v1/exercises/ex-bss/merge'] = (_) =>
          FakeBackend.json(200, {
            'exercise': {'id': 'ex-bench', 'name': 'Unilateral Bench Machine'},
            'mergeId': 'merge-1',
          });
      backend.handlers['POST /api/v1/exercises/merges/merge-1/undo'] = (_) =>
          FakeBackend.json(200, {
            'id': 'ex-bss',
            'name': 'Bulgarian Split Squats (smith)',
          });
      backend.handlers['POST /api/v1/exercises/duplicates/dismiss'] = (_) =>
          FakeBackend.json(204, '');
      await tester.tapText('Exercises');
      await tester.settle();

      expect(find.text('These look like the same exercise'), findsOneWidget);
      await tester.tap(find.text('Compare and merge'));
      await tester.settle();
      // The one with more history is picked to keep.
      expect(find.text('Keep which one?'), findsOneWidget);
      expect(find.text('Merge into Unilateral Bench Machine'), findsOneWidget);
      await tester.tap(find.text('Merge into Unilateral Bench Machine'));
      await tester.settle();

      final merge =
          backend.requests
                  .lastWhere(
                    (r) => r.key == 'POST /api/v1/exercises/ex-bss/merge',
                  )
                  .body!
              as Map;
      expect(merge['intoId'], 'ex-bench');
      expect(find.text('Merged into Unilateral Bench Machine'), findsOneWidget);
      await tester.tap(find.text('Undo'));
      await tester.settle();
      expect(
        backend.sentTo('POST /api/v1/exercises/merges/merge-1/undo'),
        hasLength(1),
      );

      await tester.tap(find.text('Not the same'));
      await tester.settle();
      final dismissed =
          backend
                  .sentTo('POST /api/v1/exercises/duplicates/dismiss')
                  .single
                  .body!
              as Map;
      expect(dismissed['exerciseIds'], ['ex-bss', 'ex-bench']);
    },
  );

  testWidgets(
    "an exercise's settings sit behind the pencil on its page; changing how weight is counted asks about past sets (FR-TRN-22, FR-TRN-47)",
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tapText('Exercises');
      await tester.settle();
      await tester.tap(find.text('Bulgarian Split Squats (smith)'));
      await tester.settle();
      expect(find.byType(ExerciseScreen), findsOneWidget);
      expect(find.text('Edit exercise'), findsNothing);

      await tester.tap(find.byTooltip('Edit details'));
      await tester.settle();
      expect(find.text('Edit exercise'), findsOneWidget);
      await tester.tap(find.text('Each side, both sides'));
      await tester.pump();
      // The preview: 60 kg each side counts 120 kg.
      await tester.scrollUntilVisible(
        find.text('120 kg'),
        120,
        scrollable: find
            .ancestor(
              of: find.text('Edit exercise'),
              matching: find.byType(Scrollable),
            )
            .first,
      );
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
      // Saved, signed in: the form closes with no error, back on the page.
      expect(find.text('Something went wrong. Try again.'), findsNothing);
      expect(find.text('Edit exercise'), findsNothing);
      expect(find.byType(ExerciseScreen), findsOneWidget);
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

  testWidgets('the builder plans rounds of a time: intervals (FR-TRN-42)', (
    tester,
  ) async {
    final backend = await openTrain(tester);
    // A made-up exercise whose sets record a time alone.
    backend.handlers['GET /api/v1/exercises'] = (_) => FakeBackend.json(200, {
      'exercises': [
        {
          'id': 'ex-easy',
          'name': 'Easy pace',
          'aliases': <String>[],
          'equipment': 'OTHER',
          'weightRule': 'AS_SHOWN',
          'weightStep': 1,
          'defaultRestSeconds': 90,
          'reviewed': true,
          'records': ['TIME'],
          'muscles': <Object?>[],
        },
      ],
    });
    await tester.tap(find.text('Build a block'));
    await tester.settle();
    await tester.tapText('Start from scratch');
    await tester.tapText('Add exercise from library');
    await tester.tap(find.text('Easy pace').last);
    await tester.settle();

    expect(find.text('Sets or rounds (1–30)'), findsOneWidget);
    expect(find.text('Reps from'), findsNothing);
    for (var i = 0; i < 5; i++) {
      await tester.tap(find.bySemanticsLabel('More sets'));
      await tester.pump();
    }
    await tester.ensureVisible(find.bySemanticsLabel('15 seconds more'));
    await tester.tap(find.bySemanticsLabel('15 seconds more'));
    await tester.pump();
    expect(find.text('1:00'), findsOneWidget);

    await tester.tapText('Save block · 1 sessions × 4 weeks');
    await tester.settle();
    final saved =
        backend.requests.lastWhere((r) => r.key == 'POST /api/v1/blocks').body!
            as Map;
    final exercise =
        ((saved['sessions'] as List).single as Map)['exercises'] as List;
    expect(exercise.single, {
      'exerciseId': 'ex-easy',
      'sets': 8,
      'repMin': 8,
      'repMax': 12,
      'targetSeconds': 60,
    });
  });

  testWidgets(
    "an exercise's page merges it with another, likely matches first (FR-TRN-02)",
    (tester) async {
      final backend = await openTrain(tester);
      backend.handlers['POST /api/v1/exercises/ex-bss/merge'] = (_) =>
          FakeBackend.json(200, {
            'exercise': {'id': 'ex-bench', 'name': 'Unilateral Bench Machine'},
            'mergeId': 'merge-1',
          });
      await tester.tapText('Exercises');
      await tester.settle();
      await tester.tap(find.text('Bulgarian Split Squats (smith)'));
      await tester.settle();

      await tester.tap(find.byTooltip('More'));
      await tester.settle();
      await tester.tap(find.text('Merge with another exercise'));
      await tester.settle();
      expect(find.text('2 sessions · 15 Nov to 22 Nov'), findsOneWidget);
      await tester.tap(find.text('Unilateral Bench Machine').last);
      await tester.settle();
      expect(find.text('Keep which one?'), findsOneWidget);
      await tester.tap(find.text('Merge into Unilateral Bench Machine'));
      await tester.settle();

      final merge = backend.requests.lastWhere(
        (r) => r.key == 'POST /api/v1/exercises/ex-bss/merge',
      );
      expect(merge.body, {'intoId': 'ex-bench'});
    },
  );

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

  /// One of your blocks: one Push session with the bench, in a superset, with
  /// a note and a starting load. Made-up figures.
  Map<String, Object?> yourBlock({String status = 'ACTIVE'}) => {
    'id': 'blk-4',
    'name': 'Block 4',
    'weeks': 5,
    'startDate': '2026-10-05',
    'status': status,
    'copiedFromBlockId': null,
    'endedAt': null,
    'sessions': [
      {
        'id': 'sess-push',
        'ord': 0,
        'name': 'Push',
        'exercises': [
          {
            'id': 'item-bench',
            'ord': 0,
            'exerciseId': 'ex-bench',
            'exerciseName': 'Unilateral Bench Machine',
            'weightRule': 'AS_SHOWN',
            'weightStep': 10,
            'sets': 4,
            'repMin': 6,
            'repMax': 10,
            'restSeconds': 150,
            'restIsDefault': false,
            'startLoad': 40,
            'supersetWithNext': true,
            'restAfter': true,
            'notes': 'Pause at the bottom',
          },
        ],
      },
    ],
  };

  Map<String, Object?> savedBlock(FakeBackend backend) =>
      (backend.requests.lastWhere((r) => r.key == 'POST /api/v1/blocks').body!
              as Map)
          .cast<String, Object?>();

  testWidgets(
    'a new block can start as a copy of one of your blocks, and start now (FR-TRN-24)',
    (tester) async {
      tester.usePhoneScreen();
      final backend = FakeBackend()..serveLibrary();
      backend.handlers['GET /api/v1/blocks'] = (_) => FakeBackend.json(200, {
        'blocks': [yourBlock()],
      });
      await tester.pumpApp(backend: backend);
      await tester.skipSplash();
      await tester.tap(find.text('Workout').last);
      await tester.settle();
      await tester.tap(find.text('Build a block'));
      await tester.settle();

      expect(find.text('COPY ONE OF YOUR BLOCKS'), findsOneWidget);
      expect(find.text('1 session · Push'), findsOneWidget);
      expect(find.text('5 weeks · running'), findsOneWidget);
      await tester.tapText('Block 4');

      expect(find.text('New block'), findsOneWidget);
      expect(find.text('Copied from Block 4'), findsOneWidget);
      expect(find.widgetWithText(TextField, 'Block 5'), findsOneWidget);
      expect(find.text('Unilateral Bench Machine'), findsOneWidget);
      expect(find.text('Start it now'), findsOneWidget);
      expect(
        find.text('Ends Block 4 today. Its logged sessions stay.'),
        findsOneWidget,
      );

      await tester.tap(find.text('Save block · 1 sessions × 5 weeks'));
      await tester.settle();

      final saved = savedBlock(backend);
      expect(saved['name'], 'Block 5');
      expect(saved['weeks'], 5);
      expect(saved['copiedFromBlockId'], 'blk-4');
      expect(saved['activate'], isTrue);
      final session = (saved['sessions'] as List).single as Map;
      expect(session.containsKey('id'), isFalse);
      expect((session['exercises'] as List).single, {
        'exerciseId': 'ex-bench',
        'sets': 4,
        'repMin': 6,
        'repMax': 10,
        'restSeconds': 150,
        'startLoad': 40,
        'supersetWithNext': true,
        'notes': 'Pause at the bottom',
      });
      expect(find.byType(BlockBuilderScreen), findsNothing);
    },
  );

  testWidgets(
    'a saved block can be copied as a new one, kept as planned, leaving the original as it was (FR-TRN-24)',
    (tester) async {
      tester.usePhoneScreen();
      final backend = FakeBackend()..serveLibrary();
      backend.handlers['GET /api/v1/blocks'] = (_) => FakeBackend.json(200, {
        'blocks': [yourBlock()],
      });
      backend.handlers['GET /api/v1/blocks/blk-4'] = (_) =>
          FakeBackend.json(200, yourBlock());
      backend.handlers['GET /api/v1/training/next'] = (_) =>
          FakeBackend.json(200, {
            'blockId': 'blk-4',
            'blockName': 'Block 4',
            'weekNo': null,
            'weeks': 5,
            'sessionTemplateId': null,
            'name': null,
            'exercises': 0,
            'sets': 0,
            'volumeToBeat': null,
            'previousSessionId': null,
            'blockComplete': false,
            'activeWorkoutId': null,
          });
      await tester.pumpApp(backend: backend);
      await tester.skipSplash();
      await tester.tap(find.text('Workout').last);
      await tester.settle();
      await tester.tap(find.text('Edit this block'));
      await tester.settle();

      expect(find.text('Edit block'), findsOneWidget);
      // The block's running, so there's nothing to start.
      expect(find.text('Start it now'), findsNothing);
      await tester.tapText('Copy as new block');

      expect(find.text('New block'), findsOneWidget);
      expect(find.text('Copied from Block 4'), findsOneWidget);
      expect(find.widgetWithText(TextField, 'Block 5'), findsOneWidget);
      await tester.tap(find.text('Start it now'));
      await tester.pump();
      expect(
        find.text('Saved as planned. Block 4 carries on.'),
        findsOneWidget,
      );

      await tester.tap(find.text('Save block · 1 sessions × 5 weeks'));
      await tester.settle();

      final saved = savedBlock(backend);
      expect(saved['copiedFromBlockId'], 'blk-4');
      expect(saved['activate'], isFalse);
      final item =
          ((saved['sessions'] as List).single as Map)['exercises'] as List;
      expect((item.single as Map).containsKey('id'), isFalse);
      expect(
        backend.requests.where((r) => r.key == 'PUT /api/v1/blocks/blk-4'),
        isEmpty,
      );
    },
  );

  test('a copy is named after its original with the next number', () {
    expect(blockCopyName('Push/Pull/Legs'), 'Push/Pull/Legs 2');
    expect(blockCopyName('Block 4'), 'Block 5');
    expect(blockCopyName('x' * 60).length, 60);
  });
}
