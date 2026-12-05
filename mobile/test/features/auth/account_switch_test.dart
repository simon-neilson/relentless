import 'dart:convert';

import 'package:flutter/widgets.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/app.dart';
import 'package:relentless/core/device_store.dart';
import 'package:relentless/core/view_cache.dart';
import 'package:relentless/features/auth/account_data.dart';
import 'package:relentless/features/auth/demo_account.dart';
import 'package:relentless/features/auth/session.dart';
import 'package:relentless/features/auth/sign_in_screen.dart';
import 'package:relentless/api/api_providers.dart';
import 'package:relentless/features/log/log_queue.dart';
import 'package:relentless/features/shell/app_shell.dart';
import 'package:relentless/features/today/today_screen.dart';
import 'package:relentless/routing/app_router.dart';
import 'package:relentless/routing/app_routes.dart';
import 'package:shared_preferences/shared_preferences.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';

/// Two made-up accounts.
const accountA = testAccount;
const accountB = '00000000-0000-4000-8000-00000000000b';

/// A log made offline by account A, waiting to be sent. Made-up words.
final _queuedLog = jsonEncode([
  {
    'id': '00000000-0000-4000-8000-0000000000a1',
    'kind': 'message',
    'saidAt': '2026-01-01T08:00:00Z',
    'logDate': '2026-01-01',
    'text': 'two made-up eggs',
  },
]);

ProviderContainer _container(WidgetTester tester) =>
    ProviderScope.containerOf(tester.element(find.byType(RelentlessApp)));

String _location(WidgetTester tester) =>
    _container(tester)
        .read(routerProvider)
        .routerDelegate
        .currentConfiguration
        .uri
        .path;

/// Signed in as A, on a page some way in, with every kind of thing the phone
/// keeps for an account: copies of screens, the Log chat, a log made
/// offline, a set still to send, and Health Connect switched on.
Future<(FakeBackend, SharedPreferencesWithCache)> _accountAOnAPage(
  WidgetTester tester,
) async {
  tester.usePhoneScreen();
  final store = await phoneStorage();
  final backend = FakeBackend()..account = accountA;
  await tester.pumpApp(backend: backend, store: store);
  await tester.skipSplash();
  await tester.pumpAndSettle();
  expect(find.byType(AppShell), findsOneWidget);
  expect(store.getString(DeviceKeys.account), accountA);

  final container = _container(tester);
  await container.read(viewCacheProvider).write('today', '{"of":"A"}');
  await store.setString(DeviceKeys.logChat, '[{"of":"A"}]');
  await store.setString(DeviceKeys.favourites, '[{"of":"A"}]');
  await store.setString(DeviceKeys.trainingNext, '{"of":"A"}');
  await store.setString(DeviceKeys.logQueue, _queuedLog);
  await store.setString(
    DeviceKeys.trainingOutbox,
    jsonEncode([
      {
        'method': 'POST',
        'path': '/api/v1/workouts/00000000-0000-4000-8000-0000000000a2/sets',
        'body': {'reps': 5},
      },
    ]),
  );
  await store.setBool(DeviceKeys.healthConnectConnected, true);
  container.invalidate(logQueueProvider);
  expect(container.read(logQueueProvider).items, hasLength(1));

  // A page some way in.
  container.read(routerProvider).go(AppRoutes.trainSessions);
  await tester.pumpAndSettle();
  expect(_location(tester), AppRoutes.trainSessions);
  return (backend, store);
}

Future<void> _signOut(WidgetTester tester) async {
  _container(tester).read(routerProvider).go(AppRoutes.profile);
  await tester.pumpAndSettle();
  await tester.tapText('Sign out');
  await tester.pumpAndSettle();
  expect(find.byType(SignInScreen), findsOneWidget);
}

/// Nothing of A's is left on the phone, in memory or on screen, and the
/// phone is B's.
Future<void> _nothingOfA(
  WidgetTester tester,
  FakeBackend backend,
  SharedPreferencesWithCache store,
) async {
  // Home, not the page A was on.
  expect(find.byType(TodayScreen), findsOneWidget);
  expect(_location(tester), AppRoutes.today);

  final container = _container(tester);
  expect(store.getString(DeviceKeys.account), accountB);
  expect(await container.read(viewCacheProvider).read('today'), isNull);
  for (final key in [
    DeviceKeys.logChat,
    DeviceKeys.favourites,
    DeviceKeys.trainingNext,
    DeviceKeys.logQueue,
    DeviceKeys.trainingOutbox,
    DeviceKeys.healthConnectConnected,
  ]) {
    expect(store.get(key), isNull, reason: key);
  }
  expect(container.read(logQueueProvider).items, isEmpty);

  // Nothing A made was sent as B.
  final sent = backend.requests.map((r) => '${r.key} ${jsonEncode(r.body)}');
  expect(sent.where((r) => r.contains('made-up eggs')), isEmpty);
  expect(sent.where((r) => r.contains('0000000000a2')), isEmpty);
}

void main() {
  group('another account signing in (FR-ACC-02)', () {
    testWidgets('signing out forgets the screens but keeps A\'s unsent work '
        'for A alone', (tester) async {
      final (_, store) = await _accountAOnAPage(tester);
      await _signOut(tester);

      final container = _container(tester);
      expect(await container.read(tokenStoreProvider).read(), isNull);
      expect(await container.read(viewCacheProvider).read('today'), isNull);
      expect(store.getString(DeviceKeys.logChat), isNull);
      expect(store.getString(DeviceKeys.trainingNext), isNull);
      // Not yet sent, and only A can send it.
      expect(store.getString(DeviceKeys.logQueue), _queuedLog);
      expect(store.getString(DeviceKeys.account), accountA);
    });

    testWidgets('B signing in with Google after A starts at home with '
        'nothing of A\'s', (tester) async {
      final (backend, store) = await _accountAOnAPage(tester);
      final before = _container(tester);
      await _signOut(tester);
      // Everything A loaded went with A's session: the app started afresh.
      expect(identical(_container(tester), before), isFalse);

      backend.account = accountB;
      await tester.tap(find.text('Continue with Google'));
      await tester.pumpAndSettle();

      await _nothingOfA(tester, backend, store);
    });

    testWidgets('a demo opened after A starts at home with nothing of A\'s', (
      tester,
    ) async {
      final (backend, store) = await _accountAOnAPage(tester);
      await _signOut(tester);

      backend.account = accountB;
      await tester.tap(find.text('Try a demo, no sign-in needed'));
      await tester.pumpAndSettle();
      await tester.tap(find.text('Made-up person'));
      await tester.pumpAndSettle();

      await _nothingOfA(tester, backend, store);
      expect(_container(tester).read(demoAccountProvider), isTrue);
    });

    testWidgets('A signing back in gets A\'s unsent log back', (tester) async {
      final (backend, store) = await _accountAOnAPage(tester);
      await _signOut(tester);

      await tester.tap(find.text('Continue with Google'));
      // The queued log may be syncing, which animates.
      await tester.settle();

      expect(find.byType(TodayScreen), findsOneWidget);
      expect(store.getString(DeviceKeys.account), accountA);
      expect(store.getString(DeviceKeys.logChat), isNull);
      expect(store.getBool(DeviceKeys.healthConnectConnected), isTrue);
      // The log is A's again: sent, or still waiting to be.
      final sent = backend.requests.any(
        (r) => jsonEncode(r.body).contains('made-up eggs'),
      );
      expect(sent || store.getString(DeviceKeys.logQueue) != null, isTrue);

      // Stops the queue's retries, and lets its last call time out.
      await tester.pumpWidget(const SizedBox());
      await tester.pump(const Duration(minutes: 6));
    });

    testWidgets('a session the server ends, then B, leaves nothing of A\'s', (
      tester,
    ) async {
      final (backend, store) = await _accountAOnAPage(tester);
      backend.handlers['POST /api/v1/auth/refresh'] = (_) =>
          FakeBackend.problem(401, 'Sign in again.');
      _container(tester).read(sessionProvider.notifier).ended();
      await tester.pumpAndSettle();
      expect(find.byType(SignInScreen), findsOneWidget);

      backend.account = accountB;
      await tester.tap(find.text('Continue with Google'));
      await tester.pumpAndSettle();

      await _nothingOfA(tester, backend, store);
    });
  });

  group('AccountData', () {
    test('every key the phone keeps is sorted into one kind', () {
      expect(
        AccountData.deviceLevel.intersection(AccountData.accountBound),
        isEmpty,
      );
      expect(DeviceKeys.all.containsAll(AccountData.deviceLevel), isTrue);
      expect(DeviceKeys.all.containsAll(AccountData.accountBound), isTrue);
      // Work still to send is never thrown away by signing out.
      for (final key in [
        DeviceKeys.logQueue,
        DeviceKeys.trainingOutbox,
        DeviceKeys.trainingFinished,
      ]) {
        expect(AccountData.copies, isNot(contains(key)));
      }
    });

    test('reads the account an access token was issued to', () {
      expect(accountOf(fakeAccessToken(account: accountB)), accountB);
      expect(accountOf('access-1'), isNull);
      expect(accountOf('a.not-base64!.c'), isNull);
      expect(accountOf(null), isNull);
    });
  });
}
