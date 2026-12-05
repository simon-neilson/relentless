import 'package:dio/dio.dart' show ResponseBody;
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/core/clock.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:relentless/features/privacy/data_privacy_screen.dart';
import 'package:relentless/features/sharing/add_code_screen.dart';
import 'package:relentless/routing/app_router.dart';
import 'package:relentless/features/sharing/sharing_screen.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Sharing with a manager, the person's side on the phone (SPEC §4.26,
/// FR-SHR-03, FR-SHR-04). Made-up people and codes.
void main() {
  final today = clockProvider.overrideWithValue(() => DateTime(2026, 12, 10));
  const workout = {
    'id': 'c1',
    'key': 'workout',
    'name': 'Workout',
    'icon': 'dumbbell',
  };
  const manager = {'displayName': 'Alex Rivera', 'title': 'Personal trainer'};

  /// Serves Sharing, with [shares] as the person's shares so far.
  void serveSharing(FakeBackend backend, List<Map<String, Object?>> shares) {
    final handlers = backend.handlers;
    handlers['GET /api/v1/me/shares'] = (_) => FakeBackend.json(200, {
      'shares': shares,
      'categories': [workout],
      'available': true,
      'unavailableReason': null,
      'maxManagers': 5,
    });
    handlers['POST /api/v1/me/shares/preview'] = (request) =>
        (request.body! as Map)['code'] == '7KQ2-M9XD-4TPA'
        ? FakeBackend.json(200, {
            'manager': manager,
            'categories': [
              {...workout, 'asked': true},
            ],
            'bodyAsked': false,
            'askedNotRecorded': const <String>[],
            'existingShareId': null,
          })
        : FakeBackend.problem(
            404,
            'That code isn’t right. Check it and try again.',
          );
    handlers['POST /api/v1/me/shares'] = (request) {
      final body = request.body! as Map;
      final share = {
        'id': 's1',
        'manager': manager,
        'categories': [workout],
        'body': body['body'],
        'since': '2026-12-04T00:00:00Z',
        'lastViewedAt': null,
      };
      shares.add(share);
      return FakeBackend.json(201, share);
    };
    handlers['DELETE /api/v1/me/shares/s1'] = (_) {
      shares.clear();
      return ResponseBody.fromString('', 204);
    };
  }

  Future<FakeBackend> openSharing(
    WidgetTester tester, {
    bool sharing = true,
    List<Map<String, Object?>>? shares,
  }) async {
    tester.usePhoneScreen();
    final backend = FakeBackend()..googleLinked = true;
    if (sharing) serveSharing(backend, shares ?? []);
    await tester.pumpApp(backend: backend, overrides: [today]);
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.settle();
    await tester.tapText('Privacy & security');
    await tester.tapText('Data & privacy');
    expect(find.byType(DataPrivacyScreen), findsOneWidget);
    return backend;
  }

  testWidgets('Data & privacy has no Sharing while the server doesn’t offer '
      'it', (tester) async {
    await openSharing(tester, sharing: false);
    expect(find.text('Sharing'), findsNothing);
  });

  testWidgets('a code asks first, says what is never shared, then shares the '
      'chosen areas', (tester) async {
    final backend = await openSharing(tester);
    await tester.tapText('No one can see your record');
    expect(find.byType(SharingScreen), findsOneWidget);

    await tester.tap(find.text('Add a code'));
    await tester.settle();
    await tester.enterText(find.byType(TextField), '7kq2-m9xd-4tpa');
    await tester.pump();
    await tester.tap(find.text('Next'));
    await tester.settle();

    expect(
      find.text(
        'Alex Rivera · Personal trainer would like to see your '
        'progress.',
      ),
      findsOneWidget,
    );
    expect(find.textContaining('never see your food, sleep, heart'), findsOne);
    final switches = tester.widgetList<SwitchListTile>(
      find.byType(SwitchListTile),
    );
    expect([for (final s in switches) s.value], [true, false]);

    await tester.tap(find.text('Share'));
    await tester.settle();

    expect(backend.sentTo('POST /api/v1/me/shares').single.body, {
      'code': '7KQ2-M9XD-4TPA',
      'categoryIds': ['c1'],
      'body': false,
    });
    expect(find.byType(SharingScreen), findsOneWidget);
    expect(find.text('Sees Workout'), findsOneWidget);
    expect(find.textContaining('Hasn’t looked yet'), findsOneWidget);
  });

  testWidgets('a code’s link opens Add a code with the code (app links)', (
    tester,
  ) async {
    final backend = await openSharing(tester);
    ProviderScope.containerOf(tester.element(find.byType(DataPrivacyScreen)))
        .read(routerProvider)
        .go('/share/7KQ2-M9XD-4TPA');
    await tester.settle();
    expect(find.byType(AddCodeScreen), findsOneWidget);
    expect(find.textContaining('Alex Rivera'), findsWidgets);
    expect(backend.sentTo('POST /api/v1/me/shares/preview'), hasLength(1));
  });

  testWidgets('a wrong code says so, and nothing is shared', (tester) async {
    final backend = await openSharing(tester);
    await tester.tapText('No one can see your record');
    await tester.tap(find.text('Add a code'));
    await tester.settle();
    await tester.enterText(find.byType(TextField), 'WRONG-CODE');
    await tester.pump();
    await tester.tap(find.text('Next'));
    await tester.settle();

    expect(find.textContaining('That code isn’t right'), findsOneWidget);
    expect(backend.sentTo('POST /api/v1/me/shares'), isEmpty);
  });

  testWidgets('stopping asks first, then the manager is gone', (tester) async {
    final backend = await openSharing(
      tester,
      shares: [
        {
          'id': 's1',
          'manager': manager,
          'categories': [workout],
          'body': true,
          'since': '2026-12-01T00:00:00Z',
          'lastViewedAt': '2026-12-07T02:00:00Z',
        },
      ],
    );
    await tester.tapText('1 person can see part of your record');
    expect(find.text('Sees Workout, Body measurements'), findsOneWidget);
    expect(find.textContaining('Looked 3 days ago'), findsOneWidget);

    await tester.tap(find.widgetWithText(TextButton, 'Stop sharing'));
    await tester.settle();
    expect(find.text('Stop sharing with Alex Rivera?'), findsOneWidget);
    await tester.tap(find.widgetWithText(TextButton, 'Stop sharing').last);
    await tester.settle();

    expect(backend.sentTo('DELETE /api/v1/me/shares/s1'), hasLength(1));
    expect(find.text('Alex Rivera'), findsNothing);
  });
}
