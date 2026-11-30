import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:go_router/go_router.dart';
import 'package:relentless/features/train/block_grid_screen.dart';
import 'package:relentless/features/train/body_map.dart';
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
    await tester.tap(find.text('Train').last);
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
    'reports by exercise, muscle with the body map, and session (FR-TRN-17 to FR-TRN-19)',
    (tester) async {
      final backend = await openTrain(tester);
      await tester.tapText('Reports');
      expect(find.byType(ReportsScreen), findsOneWidget);
      // Only exercises with a history are offered.
      expect(
        backend.requests.any(
          (r) =>
              r.key == 'GET /api/v1/exercises' &&
              r.options.queryParameters['logged'] == true,
        ),
        isTrue,
      );

      expect(find.text('108.2 kg'), findsOneWidget);
      expect(find.text('126.23 kg'), findsOneWidget);
      expect(find.text('Most reps at 98.2 kg'), findsOneWidget);
      expect(find.text('1 weeks'), findsOneWidget);

      await tester.tap(find.text('Muscles'));
      await tester.settle();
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
      expect(find.text('4 / 20'), findsOneWidget);
      expect(find.text('Against Block 3'), findsOneWidget);
      expect(find.text('5,235 (+11.9%) · 5,202 (−0.6%) · –'), findsOneWidget);
      expect(find.text('Legs'), findsNothing);
      expect(find.text('3 weeks'), findsOneWidget);
    },
  );

  testWidgets('exercise history opens Reports at that exercise, matched by '
      'name', (tester) async {
    await openTrain(tester);
    GoRouter.of(tester.element(find.byType(TrainScreen)))
        .go(AppRoutes.trainExerciseHistory('bulgarian split squats (smith)'));
    await tester.settle();

    expect(find.byType(ReportsScreen), findsOneWidget);
    final picker = find.byType(DropdownButtonFormField<String>);
    expect(
      find.descendant(
        of: picker,
        matching: find.text('Bulgarian Split Squats (smith)'),
      ),
      findsOneWidget,
    );
  });
}
