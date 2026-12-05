import 'package:dio/dio.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/train/live_session_screen.dart';
import 'package:relentless/features/train/session_edit_sheet.dart';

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

  /// A backend for a person whose menu has only the made-up category, with
  /// the session started kept in [current].
  FakeBackend serve(Map<String, Object?> current) {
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
    backend.handlers['POST /api/v1/workouts'] = (request) {
      final body = (request.body! as Map).cast<String, Object?>();
      final id = body['id']! as String;
      current
        ..clear()
        ..addAll(started(id));
      backend.handlers['POST /api/v1/workouts/$id/finish'] = (_) {
        current.addAll({
          'status': 'FINISHED',
          'endedAt': DateTime.now().toUtc().toIso8601String(),
          'summary': {
            'durationMinutes': 45,
            'sets': 0,
            'byExercise': const <Object?>[],
            'records': const <Object?>[],
            'activityEntryId': 'entry-timed',
          },
        });
        return FakeBackend.json(200, current);
      };
      return FakeBackend.json(201, current);
    };
    backend.prefixHandlers['GET /api/v1/workouts/'] = (_) =>
        FakeBackend.json(200, current);
    backend.prefixHandlers['PATCH /api/v1/workouts/'] = (request) {
      current.addAll((request.body! as Map).cast<String, Object?>());
      return FakeBackend.json(200, current);
    };
    return backend;
  }

  testWidgets('a session that records no weight is timed, with notes', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = serve({});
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

  testWidgets('a session under way can be discarded, after asking', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = serve({});
    backend.prefixHandlers['DELETE /api/v1/workouts/'] = (_) =>
        ResponseBody.fromString('', 204);
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Made-up category').last);
    await tester.settle();
    await tester.tapText('Start Timed thing');

    await tester.tap(find.byKey(const ValueKey('trainSessionMenu')));
    await tester.settle();
    await tester.tapText('Discard session');
    expect(find.text('Discard this session?'), findsOneWidget);
    // Cancel keeps it.
    await tester.tapText('Cancel');
    expect(find.byType(LiveSessionScreen), findsOneWidget);
    expect(backend.requests.where((r) => r.key.startsWith('DELETE')), isEmpty);

    await tester.tap(find.byKey(const ValueKey('trainSessionMenu')));
    await tester.settle();
    await tester.tapText('Discard session');
    await tester.tap(find.byKey(const ValueKey('trainConfirmDiscard')));
    await tester.settle();
    expect(
      backend.requests
          .where((r) => r.key.startsWith('DELETE /api/v1/workouts/'))
          .length,
      1,
    );
    expect(find.byType(LiveSessionScreen), findsNothing);
    expect(find.text('Session discarded'), findsOneWidget);
  });

  testWidgets('Finish offers to discard instead, which still asks first', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = serve({});
    backend.prefixHandlers['DELETE /api/v1/workouts/'] = (_) =>
        ResponseBody.fromString('', 204);
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Made-up category').last);
    await tester.settle();
    await tester.tapText('Start Timed thing');

    Future<void> discardFromFinish() async {
      await tester.tap(find.text('Finish').last);
      await tester.settle();
      expect(find.text('Finish this session?'), findsOneWidget);
      await tester.tap(find.byKey(const ValueKey('trainFinishDiscard')));
      await tester.settle();
      expect(find.text('Discard this session?'), findsOneWidget);
    }

    // Cancel on the second question keeps the session.
    await discardFromFinish();
    await tester.tapText('Cancel');
    expect(find.byType(LiveSessionScreen), findsOneWidget);
    expect(backend.requests.where((r) => r.key.startsWith('DELETE')), isEmpty);
    expect(backend.requests.where((r) => r.key.contains('/finish')), isEmpty);

    await discardFromFinish();
    await tester.tap(find.byKey(const ValueKey('trainConfirmDiscard')));
    await tester.settle();
    expect(
      backend.requests
          .where((r) => r.key.startsWith('DELETE /api/v1/workouts/'))
          .length,
      1,
    );
    expect(find.byType(LiveSessionScreen), findsNothing);
    expect(find.text('Session discarded'), findsOneWidget);
  });

  testWidgets('a finished session can be edited, and deleted with Undo', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = serve({});
    backend.handlers['DELETE /api/v1/entries/entry-timed'] = (_) =>
        FakeBackend.json(200, {
          'changesetId': 'change-1',
          'undoSeconds': 10,
          'entries': const <Object?>[],
        });
    await tester.pumpApp(backend: backend);
    await tester.skipSplash();
    await tester.tap(find.text('Made-up category').last);
    await tester.settle();
    await tester.tapText('Start Timed thing');
    await tester.tap(find.text('Finish').last);
    await tester.settle();
    await tester.tap(find.text('Finish').last);
    await tester.settle();

    // Renamed from the summary just after finishing.
    await tester.tap(find.byKey(const ValueKey('trainEditJustFinished')));
    await tester.settle();
    await tester.enterText(
      find.byKey(const ValueKey('trainSessionName')),
      'Renamed',
    );
    await tester.tapText('Save');
    final patch = backend.requests
        .where((r) => r.key.startsWith('PATCH /api/v1/workouts/'))
        .single;
    expect(patch.body, {'name': 'Renamed'});

    // Deleting asks first, goes through its log entry, and offers Undo.
    await tester.pump(const Duration(seconds: 6));
    await tester.settle();
    await tester.tap(find.byKey(const ValueKey('trainEditJustFinished')));
    await tester.settle();
    await tester.scrollUntilVisible(
      find.byKey(const ValueKey('trainDeleteSession')),
      200,
      scrollable: find
          .descendant(
            of: find.byType(SessionEditSheet),
            matching: find.byType(Scrollable),
          )
          .first,
    );
    await tester.tap(find.byKey(const ValueKey('trainDeleteSession')));
    await tester.settle();
    expect(find.text('Delete this session?'), findsOneWidget);
    await tester.tap(find.byKey(const ValueKey('trainConfirmDeleteSession')));
    await tester.settle();
    expect(backend.sentTo('DELETE /api/v1/entries/entry-timed'), hasLength(1));
    expect(find.text('Undo'), findsOneWidget);
  });
}
