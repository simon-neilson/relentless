import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:material_ui/material_ui.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/features/consent/consent_screen.dart';
import 'package:relentless/features/privacy/data_privacy_screen.dart';
import 'package:relentless/features/privacy/profile_data_set.dart';
import 'package:relentless/features/privacy/share_file.dart';
import 'package:relentless/features/privacy/training_history_import.dart';
import 'package:relentless/features/shell/app_shell.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

const _postConsents = 'POST /api/v1/me/consents';

void main() {
  Future<FakeBackend> openDataPrivacy(
    WidgetTester tester, {
    FakeBackend? backend,
    List<Override> overrides = const [],
  }) async {
    final fake = await tester.pumpApp(backend: backend, overrides: overrides);
    await tester.skipSplash();
    if (!fake.googleLinked && !fake.microsoftLinked) {
      // An account made before Google sign-in is asked to link first.
      await tester.pumpAndSettle();
      await tester.tap(find.text('Not now'));
      await tester.pumpAndSettle();
    }
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Privacy & security'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Data & privacy'));
    await tester.pumpAndSettle();
    expect(find.byType(DataPrivacyScreen), findsOneWidget);
    return fake;
  }

  /// A backend whose user withdrew AI processing earlier.
  FakeBackend withAiWithdrawn() {
    final backend = FakeBackend();
    backend.consents.last.addAll({
      'withdrawnAt': '2026-11-20T01:00:00Z',
      'current': false,
    });
    return backend;
  }

  Finder button(String label) => find.widgetWithText(TextButton, label);

  Object? decisions(FakeRequest request) => (request.body! as Map)['decisions'];

  group('consents (FR-DATA-04, SPEC §9.4)', () {
    testWidgets('lists all four with the version and date agreed', (
      tester,
    ) async {
      await openDataPrivacy(tester);

      for (final title in [
        'Terms of use',
        'Privacy notice',
        'Store my health information',
        'Use AI coaching from Anthropic',
      ]) {
        expect(find.text(title), findsOneWidget);
      }
      expect(find.text('Version 1 · agreed 29 Nov 2026'), findsNWidgets(4));
      // Only health data and AI processing can be withdrawn.
      expect(button('Withdraw'), findsNWidgets(2));
    });

    testWidgets(
      'withdrawing AI processing asks first, and the app carries on',
      (tester) async {
        final backend = await openDataPrivacy(tester);

        await tester.tap(button('Withdraw').last);
        await tester.pumpAndSettle();
        expect(find.text('Stop AI coaching?'), findsOneWidget);
        await tester.tap(button('Cancel'));
        await tester.pumpAndSettle();
        expect(backend.sentTo(_postConsents), isEmpty);

        await tester.tap(button('Withdraw').last);
        await tester.pumpAndSettle();
        // The dialog's own Withdraw button is the last one now.
        await tester.tap(button('Withdraw').last);
        await tester.pumpAndSettle();

        expect(decisions(backend.sentTo(_postConsents).single), [
          {'action': 'WITHDRAW', 'kind': 'AI_PROCESSING'},
        ]);
        expect(find.byType(DataPrivacyScreen), findsOneWidget);
        expect(find.text('Withdrawn 29 Nov 2026'), findsOneWidget);
      },
    );

    testWidgets('AI processing can be agreed to again, shown in full', (
      tester,
    ) async {
      final backend = await openDataPrivacy(tester, backend: withAiWithdrawn());
      expect(find.text('Withdrawn 20 Nov 2026'), findsOneWidget);

      await tester.tap(button('Agree again'));
      await tester.pumpAndSettle();
      expect(find.textContaining('outside Australia'), findsOneWidget);
      await tester.tap(button('Agree'));
      await tester.pumpAndSettle();

      expect(decisions(backend.sentTo(_postConsents).single), [
        {'action': 'GRANT', 'kind': 'AI_PROCESSING', 'version': 1},
      ]);
      expect(find.text('Withdrawn 20 Nov 2026'), findsNothing);
      expect(find.text('Version 1 · agreed 29 Nov 2026'), findsNWidgets(4));
    });

    testWidgets('someone who withdrew AI processing still opens at Today', (
      tester,
    ) async {
      await tester.pumpApp(backend: withAiWithdrawn());
      await tester.skipSplash();

      expect(find.byType(AppShell), findsOneWidget);
    });

    testWidgets(
      'withdrawing health-data consent goes back to the consent screen',
      (tester) async {
        final backend = await openDataPrivacy(
          tester,
          backend: withAiWithdrawn(),
        );

        await tester.tap(button('Withdraw'));
        await tester.pumpAndSettle();
        expect(find.text('Stop storing health information?'), findsOneWidget);
        await tester.tap(button('Withdraw').last);
        await tester.pumpAndSettle();
        expect(find.byType(ConsentScreen), findsOneWidget);

        // Agreeing again is enough: AI processing stays withdrawn.
        await tester.tapText('Store my health information');
        await tester.tapText('Agree and continue');

        expect(find.byType(AppShell), findsOneWidget);
        expect(decisions(backend.sentTo(_postConsents).last), [
          {'action': 'GRANT', 'kind': 'HEALTH_DATA', 'version': 1},
        ]);
        expect(backend.consents.last['current'], isFalse);
      },
    );
  });

  testWidgets('export hands a JSON file to the share sheet (FR-DATA-01)', (
    tester,
  ) async {
    final shared = <({String name, String mimeType, Uint8List bytes})>[];
    await openDataPrivacy(
      tester,
      overrides: [
        shareFileProvider.overrideWithValue(({
          required name,
          required mimeType,
          required bytes,
        }) async {
          shared.add((name: name, mimeType: mimeType, bytes: bytes));
        }),
      ],
    );

    await tester.tapText('Export my data');

    final file = shared.single;
    expect(file.name, 'relentless-export-2026-11-29.json');
    expect(file.mimeType, 'application/json');
    final bundle = jsonDecode(utf8.decode(file.bytes)) as Map<String, Object?>;
    expect(bundle['formatVersion'], 1);
    expect(
      (bundle['sections']! as Map).keys,
      containsAll(['profile', 'consents']),
    );
  });

  group('profile data set (temporary testing tool)', () {
    testWidgets('is hidden unless testing tools are on', (tester) async {
      await openDataPrivacy(tester);

      expect(find.text('Testing tools'), findsNothing);
    });

    testWidgets('saves the file as the API wrote it', (tester) async {
      final shared = <({String name, String mimeType, Uint8List bytes})>[];
      await openDataPrivacy(
        tester,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          shareFileProvider.overrideWithValue(({
            required name,
            required mimeType,
            required bytes,
          }) async {
            shared.add((name: name, mimeType: mimeType, bytes: bytes));
          }),
        ],
      );

      await tester.tapText('Save my profile data set');

      final file = shared.single;
      expect(file.name, startsWith('relentless-dataset-'));
      expect(file.mimeType, 'application/json');
      final set = jsonDecode(utf8.decode(file.bytes)) as Map<String, Object?>;
      expect(set['kind'], 'relentless-profile-dataset');
      expect(set['formatVersion'], 1);
    });

    testWidgets('loads a chosen file into this account once confirmed', (
      tester,
    ) async {
      final file = utf8.encode(
        jsonEncode({
          'kind': 'relentless-profile-dataset',
          'formatVersion': 1,
          'sections': <Object?>[],
        }),
      );
      final backend = await openDataPrivacy(
        tester,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          chooseDataSetFileProvider.overrideWithValue(() async => file),
        ],
      );

      await tester.tapText('Load a profile data set');
      expect(find.text('Load into this account?'), findsOneWidget);
      await tester.tap(button('Cancel'));
      await tester.pumpAndSettle();
      expect(backend.sentTo('POST /api/v1/me/dataset/import'), isEmpty);

      await tester.tapText('Load a profile data set');
      await tester.tap(button('Choose file'));
      await tester.pumpAndSettle();

      final sent = backend.sentTo('POST /api/v1/me/dataset/import').single;
      expect((sent.body! as Map)['kind'], 'relentless-profile-dataset');
      expect(
        find.text('Data set loaded. Sections: 2, interviews: 4, targets: 1.'),
        findsOneWidget,
      );
    });

    testWidgets('says so when the file is not a data set', (tester) async {
      final backend = await openDataPrivacy(
        tester,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          chooseDataSetFileProvider.overrideWithValue(
            () async => utf8.encode('not json'),
          ),
        ],
      );

      await tester.tapText('Load a profile data set');
      await tester.tap(button('Choose file'));
      await tester.pumpAndSettle();

      expect(backend.sentTo('POST /api/v1/me/dataset/import'), isEmpty);
      expect(
        find.text("That file isn't a Relentless data set."),
        findsOneWidget,
      );
    });
  });

  group('training history (FR-TRN-26, testing tool)', () {
    testWidgets('the last tool clears the phone\'s navigation bar', (
      tester,
    ) async {
      tester.usePhoneScreen();
      // Edge to edge, the system's buttons sit over the bottom 48 points.
      tester.view.padding = const FakeViewPadding(bottom: 96);
      await openDataPrivacy(
        tester,
        overrides: [testingToolsProvider.overrideWithValue(true)],
      );

      final list = find.descendant(
        of: find.byType(DataPrivacyScreen),
        matching: find.byType(Scrollable),
      );
      await tester.scrollUntilVisible(
        find.text('Backfill history'),
        200,
        scrollable: list.first,
      );
      await tester.drag(list.first, const Offset(0, -2000));
      await tester.pumpAndSettle();
      final screen = tester.view.physicalSize / tester.view.devicePixelRatio;
      final row = tester.getRect(
        find.ancestor(
          of: find.text('Backfill history'),
          matching: find.byType(ListTile),
        ),
      );
      expect(row.bottom, lessThanOrEqualTo(screen.height - 48));
    });

    Map<String, Object?> result({required bool dryRun}) => {
      'dryRun': dryRun,
      'exercises': [
        {'name': 'Leg Press', 'source': 'LIBRARY', 'matched': 'Leg Press'},
        {'name': 'Iso row', 'source': 'EXISTING', 'matched': 'Iso row'},
        {'name': 'Dragon Crunch', 'source': 'NEW', 'matched': null},
      ],
      'blocks': [
        {
          'name': '2026.1',
          'outcome': 'ADDED',
          'sessions': 3,
          'first': '2026-03-02',
          'last': '2026-03-09',
        },
      ],
      'sessionsAdded': 3,
      'setsAdded': 8,
      'lengthened': 2,
      'burnsPending': 5,
    };

    testWidgets('says what the file adds, then loads it and has the coach '
        'estimate the burns', (tester) async {
      final file = utf8.encode(
        jsonEncode({
          'exercises': [],
          'blocks': [
            {'name': '2026.1'},
            {'name': '2026.2'},
          ],
          'lengthen': {'from': '2026-11-19', 'to': '2026-11-28'},
        }),
      );
      final statuses = [
        {'running': true, 'remaining': 1},
        {'running': false, 'remaining': 0},
      ];
      final backend = FakeBackend();
      backend.handlers['POST /api/v1/training/history/import'] = (request) =>
          FakeBackend.json(
            200,
            result(dryRun: request.options.queryParameters['dryRun'] == true),
          );
      await openDataPrivacy(
        tester,
        backend: backend,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          chooseTrainingHistoryFileProvider.overrideWithValue(() async => file),
        ],
      );
      final startsOnOpen = backend
          .sentTo('POST /api/v1/workouts/burns/start')
          .length;
      // Only the burns of the sessions just loaded remain, 5 from each block;
      // the server works through them.
      backend
        ..handlers['POST /api/v1/workouts/burns/start'] = ((_) =>
            FakeBackend.json(200, {'running': true, 'remaining': 10}))
        ..handlers['GET /api/v1/workouts/burns/status'] = (_) =>
            FakeBackend.json(200, statuses.removeAt(0));

      await tester.tapText('Load training history');
      expect(find.text('Load this training history?'), findsOneWidget);
      expect(
        find.textContaining('Blocks: 1, sessions: 3, sets: 8.'),
        findsOneWidget,
      );
      expect(
        find.textContaining('1 you have, 1 from the starter library, 1 new'),
        findsOneWidget,
      );
      expect(
        find.textContaining("given the file's session length: 2."),
        findsOneWidget,
      );
      final checks = backend.sentTo('POST /api/v1/training/history/import');
      expect(checks.single.options.queryParameters['dryRun'], true);

      await tester.tap(button('Load'));
      await tester.pumpAndSettle();

      // One block at a time, oldest first; sessions already logged are given
      // their length with the last.
      final sent = backend.sentTo('POST /api/v1/training/history/import');
      expect(sent, hasLength(3));
      final steps = sent.skip(1).map((r) => r.body! as Map).toList();
      expect(steps.map((b) => (b['blocks'] as List).single['name']), [
        '2026.1',
        '2026.2',
      ]);
      expect(steps.first['lengthen'], isNull);
      expect(steps.last['lengthen'], isNotNull);
      expect(
        sent.skip(1).map((r) => r.options.queryParameters['dryRun']),
        everyElement(false),
      );
      expect(
        backend.sentTo('POST /api/v1/workouts/burns/start').length -
            startsOnOpen,
        1,
      );

      // Once saved it can be closed, since the server carries on.
      expect(find.text('0 of 10 sessions'), findsOneWidget);
      expect(find.textContaining('you can close this'), findsOneWidget);
      expect(button('Close'), findsOneWidget);
      await tester.pump(const Duration(seconds: 3));
      expect(find.text('9 of 10 sessions'), findsOneWidget);
      await tester.pump(const Duration(seconds: 3));
      expect(statuses, isEmpty);

      // The panel stays up, every stage finished, until it's closed.
      expect(find.text('Training history loaded'), findsOneWidget);
      expect(find.text('1 block, 3 sessions, 8 sets to add'), findsOneWidget);
      expect(find.text('Saved 2 blocks and 6 sessions'), findsOneWidget);
      expect(
        find.text('The coach estimated the burns of 10 sessions.'),
        findsOneWidget,
      );
      await tester.pump(const Duration(seconds: 30));
      expect(find.text('Training history loaded'), findsOneWidget);
      await tester.tap(button('Close'));
      await tester.pumpAndSettle();
      expect(find.text('Training history loaded'), findsNothing);
    });

    testWidgets('closing once the blocks are saved stops following the '
        'burns, and the server carries on', (tester) async {
      final backend = FakeBackend();
      backend.handlers['POST /api/v1/training/history/import'] = (request) =>
          FakeBackend.json(
            200,
            result(dryRun: request.options.queryParameters['dryRun'] == true),
          );
      await openDataPrivacy(
        tester,
        backend: backend,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          chooseTrainingHistoryFileProvider.overrideWithValue(
            () async => utf8.encode(
              jsonEncode({
                'exercises': [],
                'blocks': [
                  {'name': '2026.1'},
                ],
              }),
            ),
          ),
        ],
      );
      backend
        ..handlers['POST /api/v1/workouts/burns/start'] = ((_) =>
            FakeBackend.json(200, {'running': true, 'remaining': 5}))
        ..handlers['GET /api/v1/workouts/burns/status'] = (_) =>
            FakeBackend.json(200, {'running': true, 'remaining': 4});

      await tester.tapText('Load training history');
      await tester.tap(button('Load'));
      await tester.pumpAndSettle();
      await tester.pump(const Duration(seconds: 3));
      expect(find.text('1 of 5 sessions'), findsOneWidget);

      await tester.tap(button('Close'));
      await tester.pumpAndSettle();
      final asked = backend.sentTo('GET /api/v1/workouts/burns/status').length;
      await tester.pump(const Duration(seconds: 30));

      expect(find.text('Training history loaded'), findsNothing);
      expect(find.text('Loading training history'), findsNothing);
      expect(
        backend.sentTo('GET /api/v1/workouts/burns/status'),
        hasLength(asked),
      );
    });

    testWidgets('a block that fails to save says so and stays up', (
      tester,
    ) async {
      final backend = FakeBackend();
      backend.handlers['POST /api/v1/training/history/import'] = (request) {
        final blocks = ((request.body! as Map)['blocks'] as List?) ?? const [];
        final dryRun = request.options.queryParameters['dryRun'] == true;
        if (!dryRun && blocks.isNotEmpty && blocks.single['name'] == '2026.2') {
          return FakeBackend.json(503, {'title': 'Unavailable'});
        }
        return FakeBackend.json(200, result(dryRun: dryRun));
      };
      await openDataPrivacy(
        tester,
        backend: backend,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          chooseTrainingHistoryFileProvider.overrideWithValue(
            () async => utf8.encode(
              jsonEncode({
                'exercises': [],
                'blocks': [
                  {'name': '2026.1'},
                  {'name': '2026.2'},
                ],
              }),
            ),
          ),
        ],
      );

      await tester.tapText('Load training history');
      await tester.tap(button('Load'));
      await tester.pumpAndSettle();

      expect(
        find.text("Training history didn't finish loading"),
        findsOneWidget,
      );
      expect(find.textContaining('Stopped:'), findsOneWidget);
      expect(find.textContaining('Load the same file again'), findsOneWidget);
      expect(button('Close'), findsOneWidget);
    });

    testWidgets('writes nothing when cancelled', (tester) async {
      final backend = FakeBackend()
        ..handlers['POST /api/v1/training/history/import'] = (_) =>
            FakeBackend.json(200, result(dryRun: true));
      await openDataPrivacy(
        tester,
        backend: backend,
        overrides: [
          testingToolsProvider.overrideWithValue(true),
          chooseTrainingHistoryFileProvider.overrideWithValue(
            () async => utf8.encode('{"exercises": [], "blocks": []}'),
          ),
        ],
      );

      await tester.tapText('Load training history');
      await tester.tap(button('Cancel'));
      await tester.pumpAndSettle();

      expect(
        backend.sentTo('POST /api/v1/training/history/import'),
        hasLength(1),
      );
    });
  });

  group('deleting the account (FR-DATA-03)', () {
    testWidgets('confirms with Google, then signs out on this phone', (
      tester,
    ) async {
      final backend = await openDataPrivacy(tester);

      await tester.tapText('Delete my account');
      expect(find.text('Delete your account?'), findsOneWidget);
      await tester.pumpAndSettle();
      expect(
        find.text('To confirm, pick your Google account again.'),
        findsOneWidget,
      );
      expect(find.bySemanticsLabel('Password'), findsNothing);

      await tester.tap(button('Delete account'));
      await tester.pumpAndSettle();

      expect(find.byType(SignInScreen), findsOneWidget);
      expect(
        (backend.sentTo('DELETE /api/v1/me').single.body!
            as Map)['googleIdToken'],
        FakeBackend.goodGoogleToken,
      );
      expect(await const FlutterSecureStorage().read(key: 'auth.tokens'), null);
      // The tokens went with the account, so there's nothing to revoke.
      expect(backend.sentTo('POST /api/v1/auth/logout'), isEmpty);
    });

    testWidgets('an account not linked to Google yet takes the password', (
      tester,
    ) async {
      await openDataPrivacy(tester, backend: FakeBackend(googleLinked: false));

      await tester.tapText('Delete my account');
      await tester.pumpAndSettle();

      await tester.enterText(find.bySemanticsLabel('Password'), 'not-it');
      await tester.tap(button('Delete account'));
      await tester.pumpAndSettle();
      expect(find.text('The password is incorrect.'), findsOneWidget);

      await tester.enterText(
        find.bySemanticsLabel('Password'),
        FakeBackend.goodPassword,
      );
      await tester.tap(button('Delete account'));
      await tester.pumpAndSettle();

      expect(find.byType(SignInScreen), findsOneWidget);
      expect(await const FlutterSecureStorage().read(key: 'auth.tokens'), null);
    });

    testWidgets('an account that signs in with Microsoft confirms with it', (
      tester,
    ) async {
      final backend = await openDataPrivacy(
        tester,
        backend: FakeBackend(googleLinked: false, microsoftLinked: true),
      );

      await tester.tapText('Delete my account');
      await tester.pumpAndSettle();
      expect(
        find.text('To confirm, sign in with your Microsoft account again.'),
        findsOneWidget,
      );
      await tester.tap(button('Delete account'));
      await tester.pumpAndSettle();

      final sent = backend.sentTo('DELETE /api/v1/me').single.body! as Map;
      expect(sent['browserTicket'], FakeBackend.goodBrowserTicket);
      expect(sent['browserVerifier'], isNotEmpty);
      expect(find.byType(SignInScreen), findsOneWidget);
    });

    testWidgets('does nothing when cancelled', (tester) async {
      final backend = await openDataPrivacy(tester);

      await tester.tapText('Delete my account');
      await tester.tap(button('Cancel'));
      await tester.pumpAndSettle();

      expect(find.byType(DataPrivacyScreen), findsOneWidget);
      expect(backend.sentTo('DELETE /api/v1/me'), isEmpty);
    });
  });

  group('Backfill history (FR-BACK-09)', () {
    Map<String, Object?> day(String date) => {
      'date': date,
      'loggedKcal': 0,
      'activeKcal': 0,
      'activityBasis': 'NONE',
      'burn': 2000,
      'targetKcal': 1800,
      'food': {
        'kcal': 1800,
        'proteinG': 120,
        'carbsG': 180,
        'fatG': 60,
        'sugarG': 40,
        'fibreG': null,
        'alcoholStd': null,
      },
      'activity': null,
      'working': [
        'Weight fell 0.03 kg a day across 2 weigh-ins (1 Aug to 30 Aug): a '
            'deficit of 200 kcal a day at 7,700 kcal per kg.',
        'A 2-day gap uses 14% weight change and 86% your recent average.',
      ],
      'activityWorking': <String>[],
    };

    FakeBackend withHistory() {
      final backend = FakeBackend();
      backend.handlers['GET /api/v1/estimates/history'] = (_) =>
          FakeBackend.json(200, {
            'gaps': [
              {
                'from': '2025-12-20',
                'to': '2025-12-21',
                'weighIns': 4,
                'weighInsFrom': '2025-12-17',
                'weighInsTo': '2025-12-24',
                'kgPerDay': -0.03,
                'weightBalance': -231,
                'recentBalance': -200,
                'trustPercent': 14,
                'balance': -200,
                'capped': false,
                'bmr': 2000,
                'macroDays': 28,
                'estimatedKcal': 3600,
                'days': [day('2025-12-20'), day('2025-12-21')],
              },
            ],
            'days': 2,
            'estimatedKcal': 3600,
          });
      backend.handlers['POST /api/v1/estimates/history'] = (_) =>
          FakeBackend.json(201, {
            'changesetId': 'c0000000-0000-4000-8000-000000000077',
            'entries': [
              for (final date in ['2025-12-20', '2025-12-21'])
                {
                  'id':
                      'e0000000-0000-4000-8000-0000000000${date.substring(8)}',
                  'kind': 'FOOD',
                  'occurredOn': date,
                  'description': 'Backfilled estimate',
                  'source': 'ESTIMATE',
                  'provenance': 'RECONSTRUCTED',
                  'assumptions': <String>[],
                  'deleted': false,
                  'excluded': false,
                  'createdAt': '2026-11-30T11:00:00Z',
                  'food': {'kcal': 1800},
                },
            ],
            'undoSeconds': 10,
          });
      return backend;
    }

    testWidgets('shows the dry run, then saves it all with Undo', (
      tester,
    ) async {
      final backend = await openDataPrivacy(
        tester,
        backend: withHistory(),
        overrides: [testingToolsProvider.overrideWithValue(true)],
      );

      await tester.scrollUntilVisible(
        find.text('Backfill history'),
        200,
        scrollable: find
            .descendant(
              of: find.byType(DataPrivacyScreen),
              matching: find.byType(Scrollable),
            )
            .first,
      );
      await tester.ensureVisible(find.text('Backfill history'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Backfill history'));
      await tester.pumpAndSettle();

      expect(
        find.text('A dry run: nothing is saved until you tap Save.'),
        findsOneWidget,
      );
      expect(find.text('20 Dec 2025 to 21 Dec 2025'), findsOneWidget);
      expect(find.text('2 days · 3,600 kcal'), findsOneWidget);
      expect(backend.sentTo('POST /api/v1/estimates/history'), isEmpty);

      await tester.tap(find.text('Save 2 days'));
      await tester.pumpAndSettle();

      final saved = backend.sentTo('POST /api/v1/estimates/history').single;
      expect(saved.options.headers['Idempotency-Key'], isNotNull);
      expect(find.text('Backfilled 2 days'), findsOneWidget);
      expect(find.widgetWithText(SnackBarAction, 'Undo'), findsOneWidget);
    });

    testWidgets('Save clears the phone\'s navigation bar', (tester) async {
      tester.usePhoneScreen();
      // Edge to edge, the system's buttons sit over the bottom 48 points.
      tester.view.padding = const FakeViewPadding(bottom: 96);
      await openDataPrivacy(
        tester,
        backend: withHistory(),
        overrides: [testingToolsProvider.overrideWithValue(true)],
      );
      await tester.scrollUntilVisible(
        find.text('Backfill history'),
        200,
        scrollable: find
            .descendant(
              of: find.byType(DataPrivacyScreen),
              matching: find.byType(Scrollable),
            )
            .first,
      );
      await tester.ensureVisible(find.text('Backfill history'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Backfill history'));
      await tester.pumpAndSettle();

      final screen = tester.view.physicalSize / tester.view.devicePixelRatio;
      final save = tester.getRect(find.text('Save 2 days'));
      expect(save.bottom, lessThanOrEqualTo(screen.height - 48));
    });
  });
}
