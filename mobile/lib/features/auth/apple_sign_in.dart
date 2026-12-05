import 'dart:convert';
import 'dart:math';

import 'package:crypto/crypto.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:sign_in_with_apple/sign_in_with_apple.dart';

import '../../api/generated/relentless_api.dart';
import 'browser_sign_in.dart';

/// What Apple's own sign-in sheet gives back on an iPhone (FR-IOS-02), with
/// the raw nonce the server checks the token against.
typedef AppleCredential = ({
  String identityToken,
  String? authorizationCode,
  String nonce,
  String? givenName,
});

/// Sign in with Apple through Apple's own sheet, on iPhone. Tests override
/// [appleSignInProvider] with a fake.
abstract interface class AppleSignIn {
  /// Shows Apple's sheet and returns what Apple vouched for. Throws
  /// [BrowserSignInFailure]: the same ways it can fail as through the
  /// browser, so the screens tell the person the same things.
  Future<AppleCredential> credential();
}

final appleSignInProvider = Provider<AppleSignIn>(
  (_) => const PluginAppleSignIn(),
);

/// Whether this phone signs in with Apple through Apple's own sheet: an
/// iPhone, once the server has Sign in with Apple set up. Android and the
/// web go through the browser instead (D59).
// INTEGRATION(M10): the server answers /auth/apple with 503 until Simon's
// Apple setup (docs/SETUP.md §7) and the deploy wiring of APPLE_SIWA_KEY are
// done; until then /auth/providers says no and the button stays hidden.
bool appleOnThisPhone(SignInProviders? providers, {TargetPlatform? platform}) =>
    (platform ?? defaultTargetPlatform) == TargetPlatform.iOS &&
    (providers?.apple ?? false);

/// [AppleSignIn] through the sign_in_with_apple plugin
/// (ASAuthorizationController).
class PluginAppleSignIn implements AppleSignIn {
  const PluginAppleSignIn();

  @override
  Future<AppleCredential> credential() async {
    final nonce = newNonce();
    try {
      final result = await SignInWithApple.getAppleIDCredential(
        scopes: const [
          AppleIDAuthorizationScopes.email,
          AppleIDAuthorizationScopes.fullName,
        ],
        // Apple puts the nonce's hash in the token; the server hashes the raw
        // one and compares (AppleIdTokenVerifier).
        nonce: hashOf(nonce),
      );
      final token = result.identityToken;
      if (token == null || token.isEmpty) throw BrowserSignInFailure.failed;
      return (
        identityToken: token,
        authorizationCode: result.authorizationCode.isEmpty
            ? null
            : result.authorizationCode,
        nonce: nonce,
        givenName: result.givenName,
      );
    } on SignInWithAppleAuthorizationException catch (error) {
      throw error.code == AuthorizationErrorCode.canceled
          ? BrowserSignInFailure.canceled
          : BrowserSignInFailure.failed;
    } on SignInWithAppleException {
      throw BrowserSignInFailure.failed;
    }
  }

  /// 32 random bytes, base64url without padding.
  static String newNonce() {
    final random = Random.secure();
    return base64Url
        .encode(List<int>.generate(32, (_) => random.nextInt(256)))
        .replaceAll('=', '');
  }

  /// The SHA-256 of [nonce] in lower-case hex, as Apple is given it.
  static String hashOf(String nonce) =>
      sha256.convert(utf8.encode(nonce)).toString();
}
