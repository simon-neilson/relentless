import 'dart:convert';

import 'package:cryptography/cryptography.dart';
import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:relentless/api/api_problem.dart';
import 'package:relentless/api/api_providers.dart';
import 'package:relentless/api/generated/relentless_api.dart';
import 'package:relentless/api/key_interceptor.dart';
import 'package:relentless/features/auth/token_store.dart';
import 'package:relentless/features/key/device_key.dart';
import 'package:relentless/features/key/key_unlock.dart';
import 'package:relentless/features/key/passkeys.dart';

import '../../helpers/app_harness.dart';
import '../../helpers/fake_backend.dart';
import '../../helpers/fake_passkeys.dart';

// A Private account on this phone (SPEC FR-KEY-04, FR-KEY-05): the key's
// header on calls that need sign-in, being locked out, and the ways a phone
// gets a copy of its own. Made-up ids and secrets.
void main() {
  const recoveryId = '00000000-0000-4000-8000-0000000000r1';
  const deviceId = '00000000-0000-4000-8000-0000000000d1';
  const code = 'abcd-efgh-2345-6789';

  late FakeBackend backend;
  late ProviderContainer container;
  late int locks;
  late FakePasskeys passkeys;

  setUp(() {
    FlutterSecureStorage.setMockInitialValues({
      'auth.tokens': jsonEncode(freshTokens().toJson()),
    });
    backend = FakeBackend();
    locks = 0;
    passkeys = FakePasskeys();
    container = ProviderContainer(
      overrides: [
        passkeysProvider.overrideWithValue(passkeys),
        dioProvider.overrideWith(
          (ref) => buildDio(
            tokens: TokenStore(const FlutterSecureStorage()),
            onSessionEnded: () {},
            keys: ref.watch(deviceKeyStoreProvider),
            onLocked: () {
              locks++;
              ref.read(keyLockProvider.notifier).locked();
            },
            adapter: backend,
          ),
        ),
      ],
    );
    addTearDown(container.dispose);
  });

  RelentlessApi api() => container.read(apiProvider);
  DeviceKeyStore store() => container.read(deviceKeyStoreProvider);

  test('a call that needs sign-in carries the copy; a 423 locks', () async {
    await store().write('$deviceId.c2VjcmV0');
    backend.handlers['GET /api/v1/me/key'] = (_) =>
        FakeBackend.problem(423, 'Locked');

    await expectLater(api().yourKey.getMeKey(), throwsA(isA<DioException>()));

    expect(
      backend.sentTo('GET /api/v1/me/key').single.options.headers[keyHeader],
      '$deviceId.c2VjcmV0',
    );
    expect(locks, 1);
    expect(container.read(keyLockProvider), isTrue);
  });

  test('a call without sign-in never carries it', () async {
    await store().write('$deviceId.c2VjcmV0');
    final dio = container.read(dioProvider);
    backend.handlers['GET /actuator/health'] = (_) =>
        FakeBackend.json(200, {'status': 'UP'});

    await dio.get<void>('/actuator/health');

    expect(
      backend.sentTo('GET /actuator/health').single.options.headers,
      isNot(contains(keyHeader)),
    );
  });

  void serveRecovery() {
    backend.handlers['GET /api/v1/me/key'] = (_) => FakeBackend.json(200, {
      'custody': 'PRIVATE',
      'privateOffered': true,
      'copies': [
        {
          'id': recoveryId,
          'kind': 'RECOVERY',
          'label': null,
          'createdAt': '2026-12-01T00:00:00Z',
          'lastUsedAt': null,
        },
      ],
    });
    backend.handlers['POST /api/v1/me/key/copies'] = (request) {
      final presented = request.options.headers[keyHeader];
      if (presented != '$recoveryId.${recoverySecret(code)}') {
        return FakeBackend.problem(423, 'Locked');
      }
      return FakeBackend.json(201, {
        'id': deviceId,
        'kind': 'DEVICE',
        'label': 'Android phone',
        'createdAt': '2026-12-03T00:00:00Z',
        'lastUsedAt': null,
      });
    };
  }

  test('the recovery code unlocks, and the phone keeps a copy of its own, '
      'never the code', () async {
    serveRecovery();
    container.read(keyLockProvider.notifier).locked();

    await container.read(keyUnlockerProvider).unlockWithRecoveryCode(code);

    final added = backend.sentTo('POST /api/v1/me/key/copies').single;
    final body = added.body! as Map<String, Object?>;
    expect(body['kind'], 'DEVICE');
    expect(
      base64Url.decode(base64Url.normalize(body['secret']! as String)),
      hasLength(32),
    );
    expect(await store().read(), '$deviceId.${body['secret']}');
    expect(
      await const FlutterSecureStorage().read(key: 'key.copy'),
      '$deviceId.${body['secret']}',
    );
    expect(container.read(keyLockProvider), isFalse);
  });

  test('a wrong recovery code leaves the phone as it was', () async {
    serveRecovery();

    await expectLater(
      container
          .read(keyUnlockerProvider)
          .unlockWithRecoveryCode('wxyz-wxyz-wxyz-wxyz'),
      throwsA(predicate((e) => ApiProblem.from(e!).status == 423)),
    );

    expect(await store().read(), isNull);
  });

  group('a passkey', () {
    const passkeyId = '00000000-0000-4000-8000-0000000000p1';

    void servePasskey({String? stored}) {
      backend.handlers['GET /api/v1/me/key'] = (_) => FakeBackend.json(200, {
        'custody': 'PRIVATE',
        'privateOffered': true,
        'copies': [
          {
            'id': passkeyId,
            'kind': 'PASSKEY',
            'label': 'Passkey',
            'credentialId': stored ?? passkeys.credentialId,
            'createdAt': '2026-12-01T00:00:00Z',
            'lastUsedAt': null,
          },
        ],
      });
      backend.handlers['POST /api/v1/me/key/copies'] = (request) {
        if (request.options.headers[keyHeader] !=
            '$passkeyId.${passkeys.secret}') {
          return FakeBackend.problem(423, 'Locked');
        }
        return FakeBackend.json(201, {
          'id': deviceId,
          'kind': 'DEVICE',
          'label': 'Android phone',
          'createdAt': '2026-12-03T00:00:00Z',
          'lastUsedAt': null,
        });
      };
    }

    test('unlocks, and the phone keeps a copy of its own', () async {
      servePasskey();
      container.read(keyLockProvider.notifier).locked();

      expect(await container.read(keyUnlockerProvider).offersPasskey(), isTrue);
      await container.read(keyUnlockerProvider).unlockWithPasskey();

      expect(passkeys.asked.single, [passkeys.credentialId]);
      final body =
          backend.sentTo('POST /api/v1/me/key/copies').single.body!
              as Map<String, Object?>;
      expect(body['kind'], 'DEVICE');
      expect(await store().read(), '$deviceId.${body['secret']}');
      expect(container.read(keyLockProvider), isFalse);
    });

    test(
      'one that holds no copy says so and leaves the phone locked',
      () async {
        servePasskey(stored: 'b3RoZXItY3JlZGVudGlhbA');
        container.read(keyLockProvider.notifier).locked();

        await expectLater(
          container.read(keyUnlockerProvider).unlockWithPasskey(),
          throwsA(isA<NoMatchingPasskey>()),
        );
        expect(await store().read(), isNull);
        expect(container.read(keyLockProvider), isTrue);
      },
    );

    test('is made for the account and added as a copy', () async {
      backend.handlers['GET /api/v1/me'] = (_) => FakeBackend.json(200, {
        'id': '00000000-0000-4000-8000-0000000000a1',
        'email': 'someone@example.com',
      });
      backend.handlers['POST /api/v1/me/key/copies'] = (_) =>
          FakeBackend.json(201, {
            'id': passkeyId,
            'kind': 'PASSKEY',
            'label': 'Passkey',
            'credentialId': passkeys.credentialId,
            'createdAt': '2026-12-03T00:00:00Z',
            'lastUsedAt': null,
          });

      await container.read(keyUnlockerProvider).addPasskey();

      expect(passkeys.made.single.name, 'someone@example.com');
      expect(backend.sentTo('POST /api/v1/me/key/copies').single.body, {
        'credentialId': passkeys.credentialId,
        'kind': 'PASSKEY',
        'label': 'Passkey',
        'secret': passkeys.secret,
      });
    });
  });

  test('the salt is the same one the web uses', () {
    // SHA-256 of "relentless key copy v1", base64url, as the web makes it.
    expect(passkeySalt(), 'c-10uoDDxdCUJoU2oL1aJcW5l9lMGv5tPCH06L_CEiY');
  });

  test('the recovery secret is the code\'s letters and digits, upper case', () {
    expect(
      recoverySecret(' abcd-EFGH 2345-6789 '),
      base64Url.encode(ascii.encode('ABCDEFGH23456789')).replaceAll('=', ''),
    );
  });

  test(
    'approved from another device, the phone opens and keeps its copy',
    () async {
      const copy = '$deviceId.bmV3LWRldmljZS1zZWNyZXQ';
      String? publicKey;
      var approved = false;
      backend.handlers['POST /api/v1/me/key/approvals'] = (request) {
        publicKey =
            (request.body! as Map<String, Object?>)['publicKey'] as String?;
        return FakeBackend.json(201, {
          'id': 'a1',
          'code': '123456',
          'expiresAt': DateTime.now()
              .add(const Duration(minutes: 10))
              .toUtc()
              .toIso8601String(),
        });
      };
      String? sealed;
      backend.handlers['GET /api/v1/me/key/approvals/a1'] = (_) =>
          FakeBackend.json(200, {
            'status': approved ? 'APPROVED' : 'WAITING',
            'sealedCopy': approved ? sealed : null,
          });
      final unlocker = container.read(keyUnlockerProvider);

      final pending = await unlocker.startApproval();
      expect(pending.code, '123456');
      expect(await unlocker.collect(pending), ApprovalOutcome.waiting);

      sealed = await _sealAsTheServerDoes(publicKey!, copy);
      approved = true;
      expect(await unlocker.collect(pending), ApprovalOutcome.approved);
      expect(await store().read(), copy);
    },
  );

  test('an expired request says so', () async {
    backend.handlers['POST /api/v1/me/key/approvals'] = (_) => FakeBackend.json(
      201,
      {'id': 'a2', 'code': '654321', 'expiresAt': '2026-12-03T00:00:00Z'},
    );
    backend.handlers['GET /api/v1/me/key/approvals/a2'] = (_) =>
        FakeBackend.json(200, {'status': 'EXPIRED', 'sealedCopy': null});
    final unlocker = container.read(keyUnlockerProvider);

    final pending = await unlocker.startApproval();

    expect(await unlocker.collect(pending), ApprovalOutcome.expired);
    expect(await store().read(), isNull);
  });
}

/// What the server's ApprovalSeal makes: an ephemeral X25519 key, then
/// HKDF-SHA256 salted with both public keys, then AES-256-GCM.
Future<String> _sealAsTheServerDoes(String recipient, String plaintext) async {
  final recipientKey = base64Url.decode(base64Url.normalize(recipient));
  final x25519 = X25519();
  final ephemeral = await x25519.newKeyPair();
  final ephemeralPublic = (await ephemeral.extractPublicKey()).bytes;
  final shared = await x25519.sharedSecretKey(
    keyPair: ephemeral,
    remotePublicKey: SimplePublicKey(recipientKey, type: KeyPairType.x25519),
  );
  final key = await Hkdf(hmac: Hmac.sha256(), outputLength: 32).deriveKey(
    secretKey: shared,
    nonce: [...ephemeralPublic, ...recipientKey],
    info: utf8.encode('relentless device approval v1'),
  );
  final box = await AesGcm.with256bits().encrypt(
    utf8.encode(plaintext),
    secretKey: key,
  );
  return base64Url
      .encode([
        ...ephemeralPublic,
        ...box.nonce,
        ...box.cipherText,
        ...box.mac.bytes,
      ])
      .replaceAll('=', '');
}
