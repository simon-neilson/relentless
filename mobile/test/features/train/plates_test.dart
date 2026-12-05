import 'package:clock/clock.dart';
import 'package:material_ui/material_ui.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/train/rest_alerts.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_rest_alerts.dart';
import '../../helpers/fake_training.dart';

void main() {
  /// The session with its first exercise on a barbell and nothing done yet,
  /// served as the server would after warm-ups are added before it.
  Future<FakeBackend> openBarbellSession(WidgetTester tester) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    final workout = pushWeek3();
    final exercises = (workout['exercises']! as List)
        .cast<Map<String, Object?>>();
    exercises[0] = {
      ...exercises[0],
      'equipment': 'BARBELL',
      'barLoad': null,
      'warmupSets': 0,
      'setsDone': 0,
      'sets': [
        for (final s
            in (exercises[0]['sets']! as List).cast<Map<String, Object?>>())
          {...s, 'done': false, 'id': null, 'completedAt': null},
      ],
    };
    var view = backend.serveTraining(workout: workout);
    backend.handlers['PATCH /api/v1/workouts/$workoutId/exercises/${pushEntryId(0)}'] =
        (request) {
          final body = request.body! as Map;
          final n = body['warmupSets'] as int;
          final list = (view['exercises']! as List)
              .cast<Map<String, Object?>>();
          final rows = (list[0]['sets']! as List).cast<Map<String, Object?>>();
          list[0] = {
            ...list[0],
            'plannedSets': body['plannedSets'],
            'warmupSets': n,
            'sets': [
              for (var i = 1; i <= n; i++)
                {
                  'setNo': i,
                  'done': false,
                  'kind': 'WARMUP',
                  'notes': '',
                  'restSeconds': 90,
                },
              for (final r in rows) {...r, 'setNo': (r['setNo']! as int) + n},
            ],
          };
          view = {...view, 'exercises': list};
          return FakeBackend.json(200, view);
        };
    backend
        .handlers['PATCH /api/v1/exercises/${pushExercise(0)['exerciseId']}'] = (
      _,
    ) => FakeBackend.json(200, <String, Object?>{});
    await tester.pumpApp(
      backend: backend,
      overrides: [
        restAlertsProvider.overrideWithValue(FakeRestAlerts()),
        clockProvider.overrideWithValue(clock.now),
      ],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tap(find.text('Start Push'));
    await tester.settle();
    return backend;
  }

  testWidgets(
    "tapping a bar's weight shows its plates and adds warm-ups (FR-TRN-20)",
    (tester) async {
      final backend = await openBarbellSession(tester);

      // 98.2 kg can't be made with the usual plates on a 20 kg bar.
      await tester.tap(find.text('98.2').first);
      await tester.settle();
      expect(find.text("Your plates can't make 98.2 kg."), findsOneWidget);
      expect(find.text('Use 97.5 kg'), findsOneWidget);
      expect(find.text('Use 100 kg'), findsOneWidget);

      // Using the nearest below shows its plates, each side.
      await tester.tap(find.text('Use 97.5 kg'));
      await tester.settle();
      expect(find.text('20 kg bar · each side:'), findsOneWidget);
      for (final plate in ['25', '10', '2.5', '1.25']) {
        expect(find.widgetWithText(Chip, plate), findsOneWidget);
      }

      // The ramp up to it, rounded to what the plates make.
      expect(find.text('20 kg × 10'), findsOneWidget);
      expect(find.text('47.5 kg × 5'), findsOneWidget);
      expect(find.text('67.5 kg × 3'), findsOneWidget);
      expect(find.text('82.5 kg × 1'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('trainAddWarmups')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      await tester.settle();

      final patch = backend.requests
          .where(
            (r) =>
                r.key ==
                'PATCH /api/v1/workouts/$workoutId/exercises/${pushEntryId(0)}',
          )
          .single;
      expect(patch.body, {'plannedSets': 8, 'warmupSets': 4});
      // The first warm-up is open, at its weight, as a warm-up.
      expect(find.text('Complete set 1'), findsOneWidget);
      expect(find.text('20'), findsWidgets);

      // Logging it logs a warm-up.
      await tester.tap(find.text('Complete set 1'));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      final sent = backend.requests
          .where((r) => r.key == 'POST /api/v1/workouts/$workoutId/sets')
          .last;
      final body = sent.body! as Map;
      expect(body['kind'], 'WARMUP');
      expect(body['loadEntered'], 20);
      expect(body['reps'], 10);
      await tester.pump(const Duration(seconds: 200));
    },
  );

  testWidgets(
    'the bar can be changed from the sheet, and is kept (FR-TRN-20)',
    (tester) async {
      final backend = await openBarbellSession(tester);
      await tester.tap(find.text('98.2').first);
      await tester.settle();

      await tester.tap(find.byKey(const ValueKey('trainPlatesBar')));
      await tester.settle();
      await tester.enterText(
        find.byKey(const ValueKey('trainPlatesBarField')),
        '18.2',
      );
      await tester.tap(find.byKey(const ValueKey('trainPlatesBarSave')));
      await tester.pump();
      await tester.pump(const Duration(milliseconds: 100));
      await tester.settle();

      // 98.2 on an 18.2 kg bar is 40 a side.
      expect(find.text('18.2 kg bar · each side:'), findsOneWidget);
      expect(find.widgetWithText(Chip, '25'), findsOneWidget);
      expect(find.widgetWithText(Chip, '15'), findsOneWidget);
      final patch = backend.requests
          .where(
            (r) =>
                r.key ==
                'PATCH /api/v1/exercises/${pushExercise(0)['exerciseId']}',
          )
          .single;
      expect(patch.body, {'barLoad': 18.2});
    },
  );
}
