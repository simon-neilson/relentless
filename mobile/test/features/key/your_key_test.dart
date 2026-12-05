import 'package:material_ui/material_ui.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/key_interceptor.dart';
import 'package:relentless/app.dart';
import 'package:relentless/features/key/device_key.dart';
import 'package:relentless/features/key/key_unlock.dart';
import 'package:relentless/features/key/passkeys.dart';
import 'package:relentless/features/key/unlock_key_screen.dart';
import 'package:relentless/features/key/your_key_screen.dart';
import 'package:relentless/features/train/rest_alerts.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_device_auth.dart';
import '../../helpers/fake_passkeys.dart';
import '../../helpers/fake_rest_alerts.dart';

// Your key on the phone (SPEC §4.23): the screen under Settings, going
// Private, and unlocking a phone that holds no copy. Made-up ids and codes.
void main() {
  const kmsId = '00000000-0000-4000-8000-0000000000k1';
  const deviceId = '00000000-0000-4000-8000-0000000000d1';
  const recoveryId = '00000000-0000-4000-8000-0000000000r1';
  const code = 'ABCD-EFGH-2345-6789-ABCD-EFGH-2345-WXYZ';

  Map<String, Object?> copy(String id, String kind, [String? label]) => {
    'id': id,
    'kind': kind,
    'label': label,
    'createdAt': '2026-12-01T00:00:00Z',
    'lastUsedAt': null,
  };

  /// A made-up account's key, kept as the server would.
  FakeBackend serveKey(FakeBackend backend, {bool private = false}) {
    var custody = private ? 'PRIVATE' : 'STANDARD';
    final copies = [
      if (!private) copy(kmsId, 'KMS'),
      if (private) copy(recoveryId, 'RECOVERY'),
    ];
    Map<String, Object?> status() => {
      'custody': custody,
      'privateOffered': true,
      'copies': copies,
    };
    backend.handlers['GET /api/v1/me/key'] = (_) =>
        FakeBackend.json(200, status());
    backend.handlers['POST /api/v1/me/key/copies'] = (request) {
      if (custody == 'PRIVATE' &&
          request.options.headers[keyHeader] !=
              '$recoveryId.${recoverySecret(code)}') {
        return FakeBackend.problem(423, 'Locked');
      }
      final added = copy(deviceId, 'DEVICE', 'Android phone');
      copies.add(added);
      return FakeBackend.json(201, added);
    };
    backend.handlers['POST /api/v1/me/key/recovery-code'] = (_) {
      copies
        ..removeWhere((c) => c['kind'] == 'RECOVERY')
        ..add(copy(recoveryId, 'RECOVERY'));
      return FakeBackend.json(200, {'code': code});
    };
    backend.handlers['POST /api/v1/me/key/private'] = (_) {
      custody = 'PRIVATE';
      copies.removeWhere((c) => c['kind'] == 'KMS');
      return FakeBackend.json(200, status());
    };
    return backend;
  }

  Future<void> openYourKey(WidgetTester tester) async {
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Privacy & security'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Your key'));
    await tester.pumpAndSettle();
    expect(find.byType(YourKeyScreen), findsOneWidget);
  }

  testWidgets('Your key stays out of Settings until Private is offered', (
    tester,
  ) async {
    tester.usePhoneScreen();
    await tester.pumpApp(
      overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
    );
    await tester.skipSplash();
    await tester.tap(find.bySemanticsLabel('Profile'));
    await tester.pumpAndSettle();
    await tester.tap(find.text('Privacy & security'));
    await tester.pumpAndSettle();

    expect(find.text('Your key'), findsNothing);
  });

  testWidgets('going Private: what it costs, this phone\'s copy, the recovery '
      'code typed back, then Relentless\'s copy is gone', (tester) async {
    tester.usePhoneScreen();
    final auth = FakeDeviceAuth();
    final backend = serveKey(FakeBackend());
    await tester.pumpApp(
      backend: backend,
      deviceAuth: auth,
      overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
    );
    await openYourKey(tester);

    expect(find.text('Standard'), findsOneWidget);
    expect(find.text("Relentless's copy"), findsOneWidget);

    final promptsBefore = auth.prompts;
    await tester.tap(find.text('Go Private'));
    await tester.pumpAndSettle();
    expect(
      find.textContaining("your data can't be recovered, by you or by us"),
      findsOneWidget,
    );
    await tester.tap(find.text('Continue'));
    // The button spins while the code dialog is open.
    await tester.settle();

    expect(auth.prompts, promptsBefore + 1);
    expect(backend.sentTo('POST /api/v1/me/key/copies'), hasLength(1));
    expect(find.text(code), findsOneWidget);
    final goPrivate = find.descendant(
      of: find.byType(AlertDialog),
      matching: find.widgetWithText(TextButton, 'Go Private'),
    );
    expect(tester.widget<TextButton>(goPrivate).onPressed, isNull);

    await tester.enterText(
      find.descendant(
        of: find.byType(AlertDialog),
        matching: find.byType(TextField),
      ),
      'wxyz',
    );
    await tester.pump();
    await tester.tap(goPrivate);
    await tester.settle();

    expect(backend.sentTo('POST /api/v1/me/key/private'), hasLength(1));
    expect(find.text('Private'), findsOneWidget);
    expect(find.text("Relentless's copy"), findsNothing);
    expect(find.text('This one'), findsOneWidget);
    final store = ProviderScope.containerOf(
      tester.element(find.byType(RelentlessApp)),
    ).read(deviceKeyStoreProvider);
    expect(await store.read(), startsWith('$deviceId.'));
  });

  testWidgets('a locked phone unlocks with the recovery code', (tester) async {
    tester.usePhoneScreen();
    final backend = serveKey(FakeBackend(), private: true);
    await tester.pumpApp(
      backend: backend,
      overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
    );
    await tester.skipSplash();
    final container = ProviderScope.containerOf(
      tester.element(find.byType(RelentlessApp)),
    );
    container.read(keyLockProvider.notifier).locked();
    await tester.pumpAndSettle();

    expect(find.byType(UnlockKeyScreen), findsOneWidget);
    expect(find.text('Unlock your data'), findsOneWidget);

    await tester.tap(find.text('Enter your recovery code'));
    await tester.pumpAndSettle();
    await tester.enterText(find.byType(TextField), 'wrong-code-0000');
    await tester.tap(find.text('Unlock'));
    await tester.pumpAndSettle();
    expect(find.textContaining("didn't unlock your data"), findsOneWidget);

    await tester.enterText(find.byType(TextField), code.toLowerCase());
    await tester.tap(find.text('Unlock'));
    await tester.pumpAndSettle();

    expect(find.byType(UnlockKeyScreen), findsNothing);
    expect(
      await container.read(deviceKeyStoreProvider).read(),
      startsWith('$deviceId.'),
    );
  });

  testWidgets('a locked phone shows a code to approve from another device', (
    tester,
  ) async {
    tester.usePhoneScreen();
    final backend = FakeBackend();
    backend.handlers['POST /api/v1/me/key/approvals'] = (_) =>
        FakeBackend.json(201, {
          'id': 'a1',
          'code': '482913',
          'expiresAt': DateTime.now()
              .add(const Duration(minutes: 10))
              .toUtc()
              .toIso8601String(),
        });
    backend.handlers['GET /api/v1/me/key/approvals/a1'] = (_) =>
        FakeBackend.json(200, {'status': 'EXPIRED', 'sealedCopy': null});
    await tester.pumpApp(
      backend: backend,
      overrides: [restAlertsProvider.overrideWithValue(FakeRestAlerts())],
    );
    await tester.skipSplash();
    ProviderScope.containerOf(tester.element(find.byType(RelentlessApp)))
        .read(keyLockProvider.notifier)
        .locked();
    await tester.pumpAndSettle();

    await tester.tap(find.text('Approve from another device'));
    await tester.pump();
    await tester.pump(const Duration(milliseconds: 100));
    expect(find.text('482913'), findsOneWidget);
    expect(backend.sentTo('GET /api/v1/me/key/approvals/a1'), isEmpty);

    await tester.pump(UnlockKeyScreen.pollEvery);
    await tester.pump();
    expect(find.textContaining('That code expired'), findsOneWidget);
    expect(find.text('Get a new code'), findsOneWidget);
    expect(backend.sentTo('GET /api/v1/me/key/approvals/a1'), hasLength(1));
  });

  testWidgets('a locked phone offers its passkey first', (tester) async {
    tester.usePhoneScreen();
    const passkeyId = '00000000-0000-4000-8000-0000000000p1';
    final passkeys = FakePasskeys();
    final backend = FakeBackend();
    backend.handlers['GET /api/v1/me/key'] = (_) => FakeBackend.json(200, {
      'custody': 'PRIVATE',
      'privateOffered': true,
      'copies': [
        {
          ...copy(passkeyId, 'PASSKEY', 'Passkey'),
          'credentialId': passkeys.credentialId,
        },
      ],
    });
    backend.handlers['POST /api/v1/me/key/copies'] = (request) =>
        request.options.headers[keyHeader] == '$passkeyId.${passkeys.secret}'
        ? FakeBackend.json(201, copy(deviceId, 'DEVICE', 'Android phone'))
        : FakeBackend.problem(423, 'Locked');
    await tester.pumpApp(
      backend: backend,
      overrides: [
        restAlertsProvider.overrideWithValue(FakeRestAlerts()),
        passkeysProvider.overrideWithValue(passkeys),
      ],
    );
    await tester.skipSplash();
    final container = ProviderScope.containerOf(
      tester.element(find.byType(RelentlessApp)),
    );
    container.read(keyLockProvider.notifier).locked();
    await tester.pumpAndSettle();

    expect(find.text('Use your passkey'), findsOneWidget);
    expect(find.text('Approve from another device'), findsOneWidget);

    await tester.tap(find.text('Use your passkey'));
    await tester.pumpAndSettle();

    expect(find.byType(UnlockKeyScreen), findsNothing);
    expect(
      await container.read(deviceKeyStoreProvider).read(),
      startsWith('$deviceId.'),
    );
  });
}
