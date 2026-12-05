import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/features/train/live_session_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';

/// A workout with no plan (FR-TRN-28; app review, recommendation 14).
void main() {
  Map<String, Object?> emptyWorkout(String id) => {
    'id': id,
    'name': 'Workout',
    'blockId': null,
    'weekNo': null,
    'sessionTemplateId': null,
    'status': 'ACTIVE',
    'startedAt': '2026-11-29T07:12:00Z',
    'endedAt': null,
    'occurredOn': '2026-11-29',
    'notes': '',
    'volume': 0,
    'previousVolume': null,
    'previousSessionId': null,
    'pace': {'today': 0, 'last': 0, 'percent': null},
    'beatPrevious': false,
    'setsDone': 0,
    'setsPlanned': 0,
    'exercises': <Object?>[],
  };

  testWidgets('starts in one tap, then exercises are added as you go', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveLibrary();
    backend.handlers['POST /api/v1/workouts'] = (request) {
      final body = (request.body! as Map).cast<String, Object?>();
      final id = body['id']! as String;
      // Opening it asks the server for it, as the session screen does.
      backend.handlers['GET /api/v1/workouts/$id'] = (_) =>
          FakeBackend.json(200, emptyWorkout(id));
      // Taken; the phone's own copy stands until it next reads the session.
      backend.handlers['POST /api/v1/workouts/$id/exercises'] = (_) =>
          FakeBackend.json(201, <String, Object?>{});
      return FakeBackend.json(201, emptyWorkout(id));
    };
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();

    // Watch workouts don't need starting here.
    expect(find.textContaining('count on their own'), findsOneWidget);
    await tester.tapText('Start a workout');

    final start = backend.sentTo('POST /api/v1/workouts').single.body! as Map;
    // It starts as the category's main type (FR-TRN-46).
    expect(start['name'], 'Strength');
    expect(start['sessionTypeId'], 'type-strength');
    expect(start['sessionTemplateId'], isNull);
    expect(find.byType(LiveSessionScreen), findsOneWidget);
    expect(find.text('What are you doing first?'), findsOneWidget);

    await tester.tapText('Add an exercise');
    await tester.tapText('Unilateral Bench Machine');

    // It shows at once, and goes to the server for this workout only.
    expect(find.text('What are you doing first?'), findsNothing);
    expect(find.text('Unilateral Bench Machine'), findsWidgets);
    final added = backend.requests
        .where((r) => r.key.startsWith('POST') && r.key.endsWith('/exercises'))
        .single;
    expect((added.body! as Map)['exerciseId'], 'ex-bench');
  });
}
