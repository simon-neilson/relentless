import 'dart:async';

import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/features/train/block_grid_screen.dart';
import 'package:relentless/features/train/body_map.dart';
import 'package:relentless/features/train/exercise_screen.dart';
import 'package:relentless/features/train/reports_screen.dart';
import 'package:relentless/features/train/train_screen.dart';
import 'package:relentless/routing/app_routes.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

void main() {
  Future<FakeBackend> openTrain(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()
      ..serveLibrary()
      ..serveReports();
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    return backend;
  }

  testWidgets('lifting words explain themselves when tapped (NFR-UX-10)', (
    tester,
  ) async {
    await openTrain(tester);

    // With no block yet, Train says what a block is.
    await tester.tap(find.text("What's a block?"));
    await tester.settle();
    expect(find.textContaining('A block is a run of weeks'), findsOneWidget);
    await tester.tapText('Close');
    expect(find.textContaining('A block is a run of weeks'), findsNothing);
  });

  testWidgets(
    'the block grid shows each week with its change, like the spreadsheet (FR-TRN-16)',
    (tester) async {
      await openTrain(tester);
      await tester.tapText('Block grid');

      expect(find.byType(BlockGridScreen), findsOneWidget);
      expect(find.text('Block 4'), findsOneWidget);
      expect(find.text('5,235'), findsOneWidget);
      expect(find.text('▲ 11.9%'), findsOneWidget);
      expect(find.text('5,202'), findsOneWidget);
      expect(find.text('▼ 0.6%'), findsOneWidget);
      expect(find.text('live · 27%'), findsOneWidget);
      // Push starts open, with its exercises and their changes.
      expect(find.text('Unilateral Bench Machine'), findsOneWidget);
      expect(find.text('▼ 9.2%'), findsOneWidget);
      expect(find.text('4 / 20'), findsOneWidget);

      await tester.tap(find.text('Push'));
      await tester.pump();
      expect(find.text('Unilateral Bench Machine'), findsNothing);
    },
  );

  testWidgets(
    'reports by muscle with the body map, and session; a stall opens its exercise (FR-TRN-18, FR-TRN-19)',
    (tester) async {
      await openTrain(tester);
      await tester.tapText('Reports');
      expect(find.byType(ReportsScreen), findsOneWidget);
      // By exercise moved to each exercise's page (D61).
      expect(find.text('Exercise'), findsNothing);

      final map = tester.widget<BodyMap>(find.byType(BodyMap));
      expect(map.semanticsLabel, 'Body map. Most work: Mid chest, Triceps');
      expect(map.intensity, {'mid_chest': 1.0, 'triceps': 0.5});
      expect(find.text('Chest'), findsOneWidget);
      expect(find.text('4 sets · 2,163 kg'), findsOneWidget);
      expect(find.text('Back'), findsNothing);
      expect(
        find.text('Main muscles count fully; muscles it also works count 50%.'),
        findsOneWidget,
      );

      await tester.tap(find.text('Sessions'));
      await tester.settle();
      // The block: sessions against the plan, week by week.
      expect(find.text('Block 4'), findsOneWidget);
      expect(find.text('Week 2 of 3'), findsOneWidget);
      expect(find.text('of 20 sessions'), findsOneWidget);
      expect(find.text('20% done'), findsOneWidget);
      // Under way, so it's measured against the whole last block.
      expect(find.text("So far 108% of Block 3's 31,000 kg"), findsOneWidget);
      // Each session's weeks as columns: the volume, then its change.
      expect(find.text('Wk 1'), findsOneWidget);
      expect(find.text('5,235'), findsWidgets);
      expect(find.text('▲ 11.9%'), findsOneWidget);
      expect(find.text('▼ 0.6%'), findsOneWidget);
      expect(find.text('to do'), findsNothing);
      expect(find.text('Legs'), findsNothing);
      // A stall: its weeks, best and latest, and the set that beats the best.
      await tester.ensureVisible(find.text('See history'));
      await tester.settle();
      expect(find.text('3 weeks'), findsOneWidget);
      expect(find.text('108.2 kg × 5'), findsOneWidget);
      expect(find.text('98.2 kg × 7'), findsOneWidget);
      expect(
        find.text('Target to beat your best: 98.2 kg × 9'),
        findsOneWidget,
      );
      expect(find.text('Ask the coach'), findsOneWidget);

      // See history opens the exercise's page.
      await tester.tap(find.text('See history'));
      await tester.settle();
      expect(find.byType(ExerciseScreen), findsOneWidget);
      expect(find.text('126.23 kg'), findsOneWidget);
    },
  );

  testWidgets(
    "an exercise's page: records that open their set, the chart, and every session with its sets as buttons (FR-TRN-47, FR-TRN-48)",
    (tester) async {
      await openTrain(tester);
      unawaited(
        GoRouter.of(tester.element(find.byType(TrainScreen)))
            .push(AppRoutes.trainExercise('ex-bench')),
      );
      await tester.settle();

      expect(find.byType(ExerciseScreen), findsOneWidget);
      expect(find.text('Unilateral Bench Machine'), findsOneWidget);
      expect(find.text('108.2 kg'), findsOneWidget);
      expect(find.text('126.23 kg'), findsOneWidget);
      expect(find.text('No new best for 1 week'), findsOneWidget);
      // Most reps at a weight opens the set that did it.
      expect(find.text('98.2 × 7 · 22 Nov'), findsOneWidget);
      // Sessions newest first, with the change on the one before.
      await tester.ensureVisible(find.text('Push · Wk 1'));
      await tester.settle();
      expect(find.text('Push · Wk 2'), findsOneWidget);
      expect(
        tester.getTopLeft(find.text('Push · Wk 2')).dy,
        lessThan(tester.getTopLeft(find.text('Push · Wk 1')).dy),
      );
      // Each set is a button.
      expect(find.bySemanticsLabel(RegExp('Set 1.*108.2 × 5')), findsOneWidget);
    },
  );

  testWidgets('exercise history opens the exercise page, matched by name', (
    tester,
  ) async {
    await openTrain(tester);
    GoRouter.of(tester.element(find.byType(TrainScreen)))
        .go(AppRoutes.trainExerciseHistory('bulgarian split squats (smith)'));
    await tester.settle();

    expect(find.byType(ExerciseScreen), findsOneWidget);
    expect(find.text('Bulgarian Split Squats (smith)'), findsOneWidget);
  });
}
