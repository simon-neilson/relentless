import 'dart:convert';
import 'dart:math';

import 'package:crypto/crypto.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:passkeys/authenticator.dart';
import 'package:passkeys/availability.dart';
import 'package:passkeys/types.dart';
import 'package:passkeys_platform_interface/passkeys_platform_interface.dart';

import '../../api/api_config.dart';

/// A passkey's copy of a Private account's key (SPEC FR-KEY-03, ADR 0011).
///
/// A passkey that supports the PRF extension turns a fixed salt into 32 secret
/// bytes only it can make again. They're the copy's secret: the server keeps
/// the key wrapped with them and doesn't check the passkey's signature, since
/// holding the bytes is the proof. The web uses the same salt and the same
/// relying party, the API's address, so one passkey opens the key on both.
const passkeySaltText = 'relentless key copy v1';

/// The salt, base64url, as the passkey takes it.
String passkeySalt() =>
    _base64Url(sha256.convert(utf8.encode(passkeySaltText)).bytes);

/// What a passkey made for the salt, and which passkey it was.
class PasskeySecret {
  const PasskeySecret({required this.credentialId, required this.secret});

  /// The credential's id, base64url, as the API keeps it.
  final String credentialId;

  /// The PRF output, base64url: the copy's secret.
  final String secret;
}

/// The passkey's manager can't make the secret: it has no PRF (FR-KEY-03).
class NoPrf implements Exception {
  const NoPrf();
}

/// The person closed the passkey prompt, or had no passkey to choose.
class PasskeyCancelled implements Exception {
  const PasskeyCancelled();
}

/// The phone's passkeys, behind an interface so tests can stand in for them.
abstract interface class Passkeys {
  /// Whether this phone can use passkeys at all.
  Future<bool> available();

  /// Makes a passkey for the account and returns what it makes for the salt.
  Future<PasskeySecret> make({required String accountId, required String name});

  /// Asks for one of these passkeys and returns what it makes for the salt.
  Future<PasskeySecret> ask(List<String> credentialIds);
}

class PlatformPasskeys implements Passkeys {
  PlatformPasskeys({PasskeyAuthenticator? authenticator, String? relyingParty})
    : _authenticator = authenticator ?? PasskeyAuthenticator(),
      _relyingParty = relyingParty ?? Uri.parse(ApiConfig.baseUrl).host;

  final PasskeyAuthenticator _authenticator;
  final String _relyingParty;
  final _random = Random.secure();

  @override
  Future<bool> available() async {
    try {
      final AvailabilityType availability =
          defaultTargetPlatform == TargetPlatform.iOS
          ? await GetAvailability(platform: PasskeysPlatform.instance).iOS()
          : await GetAvailability(platform: PasskeysPlatform.instance)
                .android();
      return availability.hasPasskeySupport;
    } on Object {
      return false;
    }
  }

  @override
  Future<PasskeySecret> make({
    required String accountId,
    required String name,
  }) async {
    final RegisterResponseType made;
    try {
      made = await _authenticator.register(
        RegisterRequestType(
          challenge: _challenge(),
          relyingParty: RelyingPartyType(name: 'Relentless', id: _relyingParty),
          user: UserType(
            displayName: name,
            name: name,
            id: _base64Url(_uuidBytes(accountId)),
          ),
          excludeCredentials: const [],
          authSelectionType: AuthenticatorSelectionType(
            requireResidentKey: true,
            residentKey: 'required',
            userVerification: 'required',
          ),
          prf: passkeySalt(),
        ),
      );
    } on PasskeyAuthCancelledException {
      throw const PasskeyCancelled();
    }
    final prf = _prf(made.clientExtensionResults);
    if (prf?['enabled'] == false) throw const NoPrf();
    final secret = _first(prf);
    if (secret != null) {
      return PasskeySecret(credentialId: made.rawId, secret: secret);
    }
    return ask([made.rawId]);
  }

  @override
  Future<PasskeySecret> ask(List<String> credentialIds) async {
    final AuthenticateResponseType used;
    try {
      used = await _authenticator.authenticate(
        AuthenticateRequestType(
          relyingPartyId: _relyingParty,
          challenge: _challenge(),
          mediation: MediationType.Optional,
          preferImmediatelyAvailableCredentials: false,
          userVerification: 'required',
          allowCredentials: [
            for (final id in credentialIds)
              CredentialType(type: 'public-key', id: id, transports: const []),
          ],
          prf: passkeySalt(),
        ),
      );
    } on PasskeyAuthCancelledException {
      throw const PasskeyCancelled();
    } on NoCredentialsAvailableException {
      throw const PasskeyCancelled();
    }
    final secret = _first(_prf(used.clientExtensionResults));
    if (secret == null) throw const NoPrf();
    return PasskeySecret(credentialId: used.rawId, secret: secret);
  }

  String _challenge() => _base64Url(
    List.generate(32, (_) => _random.nextInt(256), growable: false),
  );
}

Map<Object?, Object?>? _prf(Map<Object?, Object?>? results) =>
    results?['prf'] as Map<Object?, Object?>?;

String? _first(Map<Object?, Object?>? prf) {
  final results = prf?['results'] as Map<Object?, Object?>?;
  final first = results?['first'] as String?;
  return first == null || first.isEmpty ? null : _trim(first);
}

/// The same secret whether the platform pads its base64url or not, so the
/// copy's header matches what the web sends.
String _trim(String base64Url) => base64Url.replaceAll('=', '');

List<int> _uuidBytes(String id) {
  final hex = id.replaceAll('-', '');
  return [
    for (var i = 0; i + 1 < hex.length; i += 2)
      int.parse(hex.substring(i, i + 2), radix: 16),
  ];
}

String _base64Url(List<int> bytes) =>
    base64Url.encode(bytes).replaceAll('=', '');

final passkeysProvider = Provider<Passkeys>((ref) => PlatformPasskeys());
