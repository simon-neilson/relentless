import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:relentless/features/train/session_kinds_screen.dart';
import 'package:relentless/features/train/sessions_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_training.dart';
import '../../helpers/goldens.dart';

typedef Json = Map<String, Object?>;

// Made-up categories, types and sessions (FR-TRN-39). Names are the
// person's data and come from the server.

const _movementId = 'c0000000-0000-4000-8000-000000000001';
const _practiceId = 'c0000000-0000-4000-8000-000000000002';
const _strengthId = 'd0000000-0000-4000-8000-000000000001';
const _rowingId = 'd0000000-0000-4000-8000-000000000002';
const _scalesId = 'd0000000-0000-4000-8000-000000000003';
const _proposalId = 'e0000000-0000-4000-8000-000000000001';

Json _type(
  String id,
  String key,
  String name,
  String icon,
  List<String> records, {
  bool archived = false,
  bool? ownBurns,
}) => {
  'id': id,
  'key': key,
  'name': name,
  'icon': icon,
  'aliases': <String>[],
  'setRecords': records,
  'totals': <Object?>[],
  'better': 'MORE',
  'burnsEnergy': ownBurns ?? true,
  'exercise': true,
  'ownSwitches': ownBurns != null,
  'archived': archived,
};

Json _categories() => {
  'categories': [
    {
      'id': _movementId,
      'key': 'movement',
      'name': 'Movement',
      'icon': 'activity',
      'description': 'Sessions that get you moving.',
      'burnsEnergy': true,
      'exercise': true,
      'archived': false,
      'types': [
        _type(_strengthId, 'strength', 'Strength', 'dumbbell', [
          'WEIGHT',
          'REPS',
        ]),
        _type(_rowingId, 'rowing', 'Rowing', 'waves', ['TIME', 'DISTANCE']),
        _type('old', 'drills', 'Old drills', 'target', [
          'DONE',
        ], archived: true),
      ],
    },
    {
      'id': _practiceId,
      'key': 'practice',
      'name': 'Practice',
      'icon': 'music',
      'burnsEnergy': false,
      'exercise': false,
      'archived': false,
      'types': [
        _type(_scalesId, 'scales', 'Scales', 'piano', [
          'COUNT',
        ], ownBurns: false),
      ],
    },
  ],
};

Json _proposals() => {
  'proposals': [
    {
      'id': _proposalId,
      'kind': 'TYPE',
      'categoryKey': 'practice',
      'type': {
        'name': 'Sight reading',
        'icon': 'book-open',
        'setRecords': ['time'],
      },
      'session': {'date': '2026-12-01', 'minutes': 15},
      'reason': 'You mentioned it twice this week and nothing fits it.',
      'status': 'PENDING',
      'source': 'COACH',
    },
  ],
};

/// Serves the categories and proposals, and records what's sent.
void _serveKinds(
  FakeBackend backend, {
  bool proposals = true,
  Json Function() proposed = _proposals,
}) {
  var pending = proposals;
  backend.handlers.addAll({
    'GET /api/v1/session-categories': (_) =>
        FakeBackend.json(200, _categories()),
    'GET /api/v1/session-categories/proposals': (_) => FakeBackend.json(
      200,
      pending ? proposed() : {'proposals': <Object?>[]},
    ),
    'POST /api/v1/session-categories/proposals/$_proposalId/accept': (_) {
      pending = false;
      return FakeBackend.json(200, {'id': _proposalId, 'status': 'ACCEPTED'});
    },
    'POST /api/v1/session-categories': (_) =>
        FakeBackend.json(200, _categories()),
    'PATCH /api/v1/session-categories/types/$_rowingId': (_) =>
        FakeBackend.json(200, _categories()),
  });
}

/// A session as `GET /workouts` lists it, of [typeId].
Json _item(String id, String name, String on, String typeId) => {
  'id': id,
  'name': name,
  'status': 'FINISHED',
  'occurredOn': on,
  'startedAt': '${on}T07:00:00Z',
  'endedAt': '${on}T07:40:00Z',
  'volume': 0,
  'sessionTypeId': typeId,
};

DateTime _now() => DateTime(2026, 12, 2, 10);

void main() {
  Future<FakeBackend> openKinds(
    WidgetTester tester, {
    bool proposals = true,
    Json Function() proposed = _proposals,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveLibrary();
    _serveKinds(backend, proposals: proposals, proposed: proposed);
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(_now)],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tapText('Categories and types');
    expect(find.byType(SessionKindsScreen), findsOneWidget);
    return backend;
  }

  group('your categories and types (FR-TRN-39)', () {
    testWidgets('lists them, with archived ones to bring back', (tester) async {
      await openKinds(tester, proposals: false);
      // The card, and the archived type's row.
      expect(find.text('Movement'), findsNWidgets(2));
      expect(find.text('Strength'), findsOneWidget);
      expect(find.text('Weight, Reps'), findsOneWidget);
      expect(find.text('Rowing'), findsOneWidget);
      expect(find.text('Time, Distance'), findsOneWidget);
      // A type with its own switches says so.
      await tester.ensureVisible(find.text('Scales'));
      expect(find.text('Count · Counts as exercise'), findsOneWidget);
      await tester.ensureVisible(find.text('Old drills'));
      expect(find.text('ARCHIVED'), findsOneWidget);
      expect(find.text('Bring back'), findsOneWidget);
    });

    testWidgets('a proposal saves nothing until you add it', (tester) async {
      final backend = await openKinds(tester);
      expect(find.text('From your coach'), findsOneWidget);
      expect(find.text('New type: Sight reading'), findsOneWidget);
      expect(find.text('In Practice'), findsOneWidget);
      expect(
        find.text(
          'Adding it also logs the session you said you did: '
          '15 min on 1 Dec.',
        ),
        findsOneWidget,
      );
      expect(
        backend.sentTo(
          'POST /api/v1/session-categories/proposals/$_proposalId/accept',
        ),
        isEmpty,
      );

      await tester.tap(find.text('Add it'));
      await tester.settle();
      expect(
        backend.sentTo(
          'POST /api/v1/session-categories/proposals/$_proposalId/accept',
        ),
        hasLength(1),
      );
      expect(find.text('Sight reading added'), findsOneWidget);
      expect(find.text('From your coach'), findsNothing);
    });

    testWidgets('sessions and figures read from a page are shown before '
        'anything is saved (FR-SRC-06)', (tester) async {
      final backend = await openKinds(
        tester,
        proposed: () => {
          'proposals': [
            {
              'id': _proposalId,
              'kind': 'PAGE',
              'typeId': _scalesId,
              'sessions': [
                {'date': '2026-11-30', 'minutes': 20},
                {'date': '2026-12-01', 'minutes': 35},
              ],
              'totals': [
                {
                  'key': 'pieces_learned',
                  'name': 'Pieces learned',
                  'unit': 'pieces',
                  'report': 'LATEST',
                  'value': 7,
                  'date': '2026-12-01',
                },
              ],
              'reason': 'A made-up progress page.',
              'status': 'PENDING',
              'source': 'ASSISTANT',
            },
          ],
        },
      );
      expect(find.text('From a page you shared: Scales'), findsOneWidget);
      expect(find.text('20 min on 30 Nov'), findsOneWidget);
      expect(find.text('35 min on 1 Dec'), findsOneWidget);
      // A figure is one of the type's totals, never a session.
      expect(
        find.text('Pieces learned: 7 pieces, read on 1 Dec'),
        findsOneWidget,
      );
      expect(
        backend.sentTo(
          'POST /api/v1/session-categories/proposals/$_proposalId/accept',
        ),
        isEmpty,
      );
      await tester.tap(find.text('Add it'));
      await tester.settle();
      expect(
        backend.sentTo(
          'POST /api/v1/session-categories/proposals/$_proposalId/accept',
        ),
        hasLength(1),
      );
    });

    testWidgets('adds a category', (tester) async {
      final backend = await openKinds(tester, proposals: false);
      await tester.tap(find.text('Add a category'));
      await tester.settle();
      await tester.enterText(
        find.widgetWithText(TextField, 'Name'),
        'Recovery',
      );
      await tester.tap(find.text('Counts as exercise'));
      await tester.pump();
      await tester.ensureVisible(find.byTooltip('leaf'));
      await tester.pump();
      await tester.tap(find.byTooltip('leaf'));
      await tester.pump();
      await tester.tapText('Save');
      await tester.settle();

      expect(backend.sentTo('POST /api/v1/session-categories').single.body, {
        'name': 'Recovery',
        'icon': 'leaf',
        'burnsEnergy': false,
        'exercise': true,
        'prompts': <Object?>[],
      });
      expect(find.text('Recovery saved'), findsOneWidget);
    });

    testWidgets('a category can carry prompts (FR-NOT-05)', (tester) async {
      final backend = await openKinds(tester, proposals: false);
      await tester.tap(find.text('Add a category'));
      await tester.settle();
      await tester.enterText(find.widgetWithText(TextField, 'Name'), 'Reading');
      await tester.ensureVisible(find.text('Add a prompt'));
      await tester.tap(find.text('Add a prompt'));
      await tester.pump();
      await tester.enterText(
        find.widgetWithText(TextField, 'Prompt'),
        'Look up from the page.',
      );
      await tester.tap(find.text('Every 30 min'));
      await tester.settle();
      await tester.tap(find.text('Every 20 min').last);
      await tester.settle();
      await tester.tapText('Save');
      await tester.settle();

      final sent = backend.sentTo('POST /api/v1/session-categories').single;
      expect((sent.body as Map)['prompts'], [
        {'text': 'Look up from the page.', 'everyMinutes': 20},
      ]);
    });

    testWidgets('edits what a type records; done stands alone', (tester) async {
      final backend = await openKinds(tester, proposals: false);
      await tester.tap(find.text('Rowing'));
      await tester.settle();
      expect(find.text('Edit Rowing'), findsOneWidget);

      await tester.ensureVisible(find.widgetWithText(FilterChip, 'Count'));
      await tester.tap(find.widgetWithText(FilterChip, 'Count'));
      await tester.pump();
      await tester.tap(find.widgetWithText(FilterChip, 'Done'));
      await tester.pump();
      await tester.tap(find.widgetWithText(FilterChip, 'Time'));
      await tester.pump();
      await tester.ensureVisible(find.text('Save'));
      await tester.tap(find.text('Save'));
      await tester.settle();

      expect(
        backend
            .sentTo('PATCH /api/v1/session-categories/types/$_rowingId')
            .single
            .body,
        {
          'aliases': <Object?>[],
          'followCategory': true,
          'icon': 'waves',
          'name': 'Rowing',
          'setRecords': ['TIME'],
        },
      );
    });
  });

  testWidgets('Sessions filters by category (FR-TRN-25, FR-TRN-39)', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..serveLibrary();
    _serveKinds(backend, proposals: false);
    backend.handlers['GET /api/v1/workouts'] = (_) => FakeBackend.json(200, {
      'workouts': [
        _item('w-1', 'Morning row', '2026-12-02', _rowingId),
        _item('w-2', 'Evening scales', '2026-12-01', _scalesId),
      ],
    });
    await tester.pumpApp(
      backend: backend,
      overrides: [clockProvider.overrideWithValue(_now)],
    );
    await tester.skipSplash();
    await tester.tap(find.text('Workout').last);
    await tester.settle();
    await tester.tapText('Sessions');
    expect(find.byType(SessionsScreen), findsOneWidget);
    expect(find.text('Morning row'), findsOneWidget);
    expect(find.text('Evening scales'), findsOneWidget);

    await tester.tap(find.widgetWithText(FilterChip, 'Practice'));
    await tester.settle();
    expect(find.text('Morning row'), findsNothing);
    expect(find.text('Evening scales'), findsOneWidget);

    await tester.tap(find.widgetWithText(FilterChip, 'All categories'));
    await tester.settle();
    expect(find.text('Morning row'), findsOneWidget);
  });

  testWidgets('golden: categories and types', skip: skipGoldens, (
    tester,
  ) async {
    await openKinds(tester);
    await expectLater(
      find.byType(SessionKindsScreen),
      matchesGoldenFile('../../goldens/images/train_session_kinds.png'),
    );
  });

  testWidgets('golden: editing a type', skip: skipGoldens, (tester) async {
    await openKinds(tester, proposals: false);
    await tester.tap(find.text('Rowing'));
    await tester.settle();
    await expectLater(
      find.byType(MaterialApp),
      matchesGoldenFile('../../goldens/images/train_session_type_edit.png'),
    );
  });
}
