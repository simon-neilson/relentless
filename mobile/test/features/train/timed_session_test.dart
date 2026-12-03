import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/live_session_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// A session whose type records no weight (FR-TRN-40): its live screen is
/// its running time, its notes and Finish, with nothing about kg, sets or a
/// first exercise to pick. The category and type are made up, as a
/// person's own would be: no code names one.
void main() {
  Map<String, Object?> catalog() {
    final starter = FakeBackend.starterSessionCatalog();
    return {
      ...starter,
      'categories': [
        ...(starter['categories']! as List),
        {
          'id': 'cat-made-up',
          'key': 'made_up',
          'name': 'Made-up category',
          'icon': 'book-open',
          'burnsEnergy': false,
          'exercise': false,
          'archived': false,
          'metrics': const <Object?>[],
          'types': [
            {
              'id': 'type-timed',
              'key': 'timed',
              'name': 'Timed thing',
              'icon': 'book-open',
              'setRecords': ['time'],
              'burnsEnergy': false,
              'archived': false,
              'metrics': const <Object?>[],
            },
          ],
        },
      ],
    };
  }

  Map<String, Object?> started(String id) => {
    'id': id,
    'name': 'Timed thing',
    'sessionTypeId': 'type-timed',
    'blockId': null,
    'weekNo': null,
    'sessionTemplateId': null,
    'status': 'ACTIVE',
    'startedAt': DateTime.now().toUtc().toIso8601String(),
    'endedAt': null,
    'occurredOn': '2026-12-03',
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

  testWidgets('a session that records no weight is timed, with notes', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.menu = {
      'categories': [
        {
          'categoryId': 'cat-made-up',
          'key': 'made_up',
          'name': 'Made-up category',
          'icon': 'book-open',
          'mainTypeId': 'type-timed',
          'mainTypeName': 'Timed thing',
        },
      ],
      'arranged': true,
      'mainTypeId': 'type-timed',
    };
    backend.handlers['GET /api/v1/session-categories'] = (_) =>
        FakeBackend.json(200, catalog());
    backend.handlers['GET /api/v1/exercises'] = (_) =>
        FakeBackend.json(200, {'exercises': <Object?>[]});
    late Map<String, Object?> view;
    backend.handlers['POST /api/v1/workouts'] = (request) {
      final body = (request.body! as Map).cast<String, Object?>();
      final id = body['id']! as String;
      view = started(id);
      backend.handlers['POST /api/v1/workouts/$id/finish'] = (_) {
        view = {
          ...view,
          'status': 'FINISHED',
          'endedAt': DateTime.now().toUtc().toIso8601String(),
          'summary': {
            'durationMinutes': 45,
            'sets': 0,
            'byExercise': const <Object?>[],
            'records': const <Object?>[],
          },
        };
        return FakeBackend.json(200, view);
      };
      return FakeBackend.json(201, view);
    };
    backend.prefixHandlers['GET /api/v1/workouts/'] = (_) =>
        FakeBackend.json(200, view);
    backend.prefixHandlers['PATCH /api/v1/workouts/'] = (request) {
      view = {...view, ...(request.body! as Map).cast<String, Object?>()};
      return FakeBackend.json(200, view);
    };
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Made-up category').last);
    await tester.settle();

    await tester.tapText('Start Timed thing');
    final start = backend.sentTo('POST /api/v1/workouts').single.body! as Map;
    expect(start['sessionTypeId'], 'type-timed');
    expect(find.byType(LiveSessionScreen), findsOneWidget);

    // Its time, type and category, and nothing about weights.
    expect(
      find.text('Timed from when you started until you finish.'),
      findsOneWidget,
    );
    expect(
      find.textContaining(RegExp('made-up category', caseSensitive: false)),
      findsWidgets,
    );
    expect(find.textContaining('kg'), findsNothing);
    expect(find.textContaining('sets'), findsNothing);
    expect(find.text('What are you doing first?'), findsNothing);
    expect(find.text('All sets done'), findsNothing);
    // With no exercises of its type in the library, nothing offers one.
    expect(find.text('Add from your library'), findsNothing);

    // Notes go to the session once typing stops.
    await tester.enterText(
      find.byKey(const ValueKey('trainSessionNotes')),
      'Chapter three',
    );
    await tester.pump(const Duration(seconds: 1));
    await tester.settle();
    final patch = backend.requests
        .where((r) => r.key.startsWith('PATCH /api/v1/workouts/'))
        .last;
    expect((patch.body! as Map)['notes'], 'Chapter three');

    // Finish is there from the start, and says how long it ran.
    FocusManager.instance.primaryFocus?.unfocus();
    await tester.settle();
    expect(find.text('Finish'), findsNWidgets(2));
    await tester.tap(find.text('Finish').last);
    await tester.settle();
    expect(find.text('Finish this session?'), findsOneWidget);
    expect(find.textContaining('so far'), findsOneWidget);
    expect(find.textContaining('sets'), findsNothing);

    // Its summary leads with its minutes, with its notes, and nothing
    // about volume, sets or a burn its type doesn't have.
    await tester.tap(find.text('Finish').last);
    await tester.settle();
    expect(
      find.textContaining(RegExp('session complete', caseSensitive: false)),
      findsOneWidget,
    );
    expect(find.text('45 min'), findsOneWidget);
    expect(find.text('Chapter three'), findsOneWidget);
    expect(find.textContaining('kg'), findsNothing);
    expect(find.text('Sets'), findsNothing);
    expect(find.text('Active'), findsNothing);
    expect(find.text('By exercise'), findsNothing);
  });
}
