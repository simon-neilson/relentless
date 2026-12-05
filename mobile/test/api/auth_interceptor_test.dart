import 'dart:async';
import 'dart:convert';

import 'package:dio/dio.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_providers.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/features/auth/token_store.dart';

import '../helpers/app_harness.dart';
import '../helpers/fake_backend.dart';

void main() {
  late FakeBackend backend;
  late TokenStore tokens;
  late RelentlessApi api;
  late int sessionsEnded;

  /// The access token the fake server accepts. It changes on each refresh.
  late String validAccess;

  Future<void> signedInWith(AuthTokens current) async {
    FlutterSecureStorage.setMockInitialValues({
      'auth.tokens': jsonEncode(current.toJson()),
    });
    tokens = TokenStore(const FlutterSecureStorage());
    validAccess = current.accessToken;
  }

  setUp(() async {
    backend = FakeBackend();
    sessionsEnded = 0;
    backend.handlers['GET /api/v1/me'] = (request) =>
        request.authorization == 'Bearer $validAccess'
        ? FakeBackend.json(200, {'email': 'someone@example.test'})
        : FakeBackend.problem(401, 'Unauthorized');
    backend.handlers['POST /api/v1/auth/refresh'] = (request) {
      final issued = backend.tokens();
      validAccess = issued['accessToken']! as String;
      return FakeBackend.json(200, issued);
    };
    await signedInWith(freshTokens(access: 'access-0'));
    api = RelentlessApi(
      buildDio(
        tokens: tokens,
        onSessionEnded: () => sessionsEnded++,
        adapter: backend,
      ),
    );
  });

  AuthTokens expired() => AuthTokens(
    accessToken: 'access-0',
    accessExpiresAt: DateTime.now().subtract(const Duration(minutes: 1)),
    refreshToken: 'refresh-0',
    refreshExpiresAt: DateTime.now().add(const Duration(days: 30)),
  );

  test(
    'adds the access token to calls that need one, and only those',
    () async {
      await api.me.getMe();
      await api.auth.postAuthLogin(
        body: const LoginRequest(
          email: 'someone@example.test',
          password: FakeBackend.goodPassword,
        ),
      );

      expect(
        backend.sentTo('GET /api/v1/me').single.authorization,
        'Bearer access-0',
      );
      expect(
        backend.sentTo('POST /api/v1/auth/login').single.authorization,
        isNull,
      );
    },
  );

  test('renews an expired access token before the call', () async {
    await signedInWith(expired());

    final profile = await api.me.getMe();

    expect(profile.email, 'someone@example.test');
    expect(backend.sentTo('POST /api/v1/auth/refresh'), hasLength(1));
    expect(
      (backend.sentTo('POST /api/v1/auth/refresh').single.body!
          as Map)['refreshToken'],
      'refresh-0',
    );
    expect((await tokens.read())!.refreshToken, 'refresh-1');
  });

  test(
    'calls made together share one refresh, because a refresh token works once',
    () async {
      await signedInWith(expired());
      // All three calls read the expired token before any of them can start a
      // refresh, as on a cold start when the first read goes to the Keystore.
      tokens = _GatedTokenStore(readers: 3);
      api = RelentlessApi(
        buildDio(tokens: tokens, onSessionEnded: () {}, adapter: backend),
      );

      await Future.wait([api.me.getMe(), api.me.getMe(), api.me.getMe()]);

      expect(backend.sentTo('POST /api/v1/auth/refresh'), hasLength(1));
      expect(
        backend
            .sentTo('GET /api/v1/me')
            .map((request) => request.authorization),
        everyElement('Bearer access-1'),
      );
    },
  );

  test(
    'renews and retries once when the server says the token has expired',
    () async {
      // The phone thinks access-0 is fine; the server has moved on.
      validAccess = 'access-elsewhere';

      await Future.wait([api.me.getMe(), api.me.getMe(), api.me.getMe()]);

      expect(backend.sentTo('POST /api/v1/auth/refresh'), hasLength(1));
      expect(
        backend.sentTo('GET /api/v1/me').last.authorization,
        'Bearer access-1',
      );
    },
  );

  test('uses tokens that background sync renewed, instead of spending the old refresh token', () async {
    await signedInWith(expired());
    api = RelentlessApi(
      buildDio(
        tokens: tokens,
        onSessionEnded: () => sessionsEnded++,
        adapter: backend,
      ),
    );
    await tokens.read();
    // Background sync, in its own isolate, renews and stores new tokens.
    final renewed = freshTokens(access: 'access-bg', refresh: 'refresh-bg');
    await TokenStore(const FlutterSecureStorage()).write(renewed);
    validAccess = 'access-bg';

    await api.me.getMe();

    expect(backend.sentTo('POST /api/v1/auth/refresh'), isEmpty);
    expect(
      backend.sentTo('GET /api/v1/me').single.authorization,
      'Bearer access-bg',
    );
    expect(sessionsEnded, 0);
  });

  test('ends the session when the server refuses the refresh token', () async {
    await signedInWith(expired());
    backend.handlers['POST /api/v1/auth/refresh'] = (_) =>
        FakeBackend.problem(401, 'Please sign in again.');

    await expectLater(api.me.getMe(), throwsA(isA<DioException>()));

    expect(sessionsEnded, 1);
    expect(await tokens.read(), isNull);
  });

  test('keeps the tokens when the refresh fails for lack of network', () async {
    await signedInWith(expired());
    backend.handlers['POST /api/v1/auth/refresh'] = (request) =>
        throw DioException.connectionError(
          requestOptions: request.options,
          reason: 'offline',
        );

    await expectLater(api.me.getMe(), throwsA(isA<DioException>()));

    expect(sessionsEnded, 0);
    expect((await tokens.read())!.refreshToken, 'refresh-0');
  });

  test(
    "doesn't send a call that needs a token when no one is signed in",
    () async {
      FlutterSecureStorage.setMockInitialValues({});
      tokens = TokenStore(const FlutterSecureStorage());
      api = RelentlessApi(
        buildDio(tokens: tokens, onSessionEnded: () {}, adapter: backend),
      );

      await expectLater(api.me.getMe(), throwsA(isA<DioException>()));
      expect(backend.sentTo('GET /api/v1/me'), isEmpty);
    },
  );
}

/// Holds every read until [readers] reads are waiting, then lets them all go.
class _GatedTokenStore extends TokenStore {
  _GatedTokenStore({required this.readers})
    : super(const FlutterSecureStorage());

  final int readers;
  final _gate = Completer<void>();
  int _waiting = 0;

  @override
  Future<AuthTokens?> read() async {
    final tokens = await super.read();
    if (!_gate.isCompleted) {
      if (++_waiting == readers) _gate.complete();
      await _gate.future;
    }
    return tokens;
  }
}
