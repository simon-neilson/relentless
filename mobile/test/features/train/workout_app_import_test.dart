import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/train/workout_app_import.dart';
import 'package:relentless/features/train/workout_app_import_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

typedef Json = Map<String, Object?>;

DateTime _now() => DateTime(2026, 12, 2, 10);

/// What a made-up export adds, or would add, as the API says it.
Json _result({
  required bool dryRun,
  String unit = 'KG',
  bool fromFile = false,
}) => {
  'dryRun': dryRun,
  'weightUnit': unit,
  'unitFromFile': fromFile,
  'sessionsInFile': 4,
  'sessionsAdded': 3,
  'setsAdded': 18,
  'first': '2026-05-04',
  'last': '2026-05-12',
  'duplicates': [
    {
      'date': '2026-05-08',
      'name': 'Upper',
      'reason': 'IN_TRAIN',
      'matched': 'Push',
    },
  ],
  'duplicateCount': 1,
  'exercises': [
    {
      'name': 'Bench Press (Barbell)',
      'source': 'EXISTING',
      'matched': 'Flat bench',
      'sets': 9,
    },
    {'name': 'Dragon Crunch', 'source': 'NEW', 'matched': null, 'sets': 3},
  ],
  'leftOut': ['1 row isn\'t a set (rest timers and notes), so it\'s left out.'],
  'burnsPending': 0,
};

void main() {
  testWidgets(
    'Import from another app previews the file, then adds it (FR-TRN-50)',
    (tester) async {
      tester.usePhoneScreen();
      final backend = FakeBackend()..serveLibrary();
      backend.handlers['GET /api/v1/workouts'] = (_) =>
          FakeBackend.json(200, {'workouts': <Object?>[]});
      backend.handlers['POST /api/v1/training/history/workout-app'] =
          (request) {
            final query = request.options.queryParameters;
            return FakeBackend.json(
              200,
              _result(
                dryRun: query['dryRun'] == true,
                unit: query['weightUnit'] as String,
              ),
            );
          };
      await tester.pumpApp(
        backend: backend,
        overrides: [
          clockProvider.overrideWithValue(_now),
          chooseWorkoutCsvProvider.overrideWithValue(
            () async => Uint8List.fromList(utf8.encode('Date,Workout Name\n')),
          ),
        ],
      );
      await tester.skipSplash();
      await tester.tap(find.text('Workout').last);
      await tester.settle();
      await tester.tapText('Sessions');
      await tester.tap(find.byTooltip('Import from another app'));
      await tester.settle();
      expect(find.byType(WorkoutAppImportScreen), findsOneWidget);

      await tester.tap(find.byKey(const ValueKey('trainImportChoose')));
      await tester.settle();

      expect(find.text('3 sessions · 18 sets'), findsOneWidget);
      expect(find.text('4 May 2026 to 12 May 2026'), findsOneWidget);
      expect(find.text('Same as Push in Train'), findsOneWidget);
      expect(find.text('Yours: Flat bench'), findsOneWidget);
      // The file doesn't say its unit, so it can be changed, and read again.
      expect(find.text('WEIGHTS IN THIS FILE ARE IN'), findsOneWidget);
      final checks = backend.sentTo(
        'POST /api/v1/training/history/workout-app',
      );
      expect(checks.single.options.queryParameters['dryRun'], true);

      await tester.tap(find.text('lb'));
      await tester.settle();
      final again = backend.sentTo('POST /api/v1/training/history/workout-app');
      expect(again.last.options.queryParameters['weightUnit'], 'LB');
      expect(again.last.options.queryParameters['dryRun'], true);

      await tester.tap(find.byKey(const ValueKey('trainImportGo')));
      await tester.settle();
      final sent = backend.sentTo('POST /api/v1/training/history/workout-app');
      expect(sent.last.options.queryParameters['dryRun'], false);
      expect(sent.last.options.queryParameters['weightUnit'], 'LB');
      expect(find.text('Added 3 sessions'), findsOneWidget);
      expect(find.text('Burns worked out.'), findsOneWidget);
    },
  );
}
