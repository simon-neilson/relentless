import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:google_sign_in/google_sign_in.dart';

/// The OAuth web client ID the backend checks Google ID tokens against, set
/// at build time by `tool/build_phone_apk.sh`. Empty means Google sign-in
/// isn't set up for this build.
const googleServerClientId = String.fromEnvironment('GOOGLE_SERVER_CLIENT_ID');

/// The iPhone app's own OAuth client ID (FR-IOS-02), set at build time from
/// the repo variable `GOOGLE_OAUTH_IOS_CLIENT_ID`. Google on iPhone needs it
/// beside the web one; ID tokens are still asked for the web client, so the
/// API's check is unchanged. Empty means Google isn't set up on this iPhone
/// build. Its reversed form is the URL scheme in Info.plist
/// (`GOOGLE_REVERSED_CLIENT_ID`, mobile/README.md "The iPhone app").
// INTEGRATION(M10): an iOS OAuth client in Google Cloud for bundle
// app.relentless, passed to the iPhone build with its reversed id (SETUP §7).
const googleIosClientId = String.fromEnvironment('GOOGLE_IOS_CLIENT_ID');

/// Gets Google ID tokens from Android's Credential Manager, or Google's
/// sign-in sheet on iPhone (FR-ACC-01, FR-IOS-02). Tests
/// override [googleIdTokensProvider] with a fake.
abstract interface class GoogleIdTokens {
  /// Whether this build can sign in with Google at all.
  bool get available;

  /// Asks the user to pick a Google account, and returns a fresh ID token for
  /// it. Throws [GoogleSignInFailure].
  Future<String> idToken();

  /// A fresh ID token for the account the user picked before, without asking,
  /// or null if that isn't possible without the account picker.
  Future<String?> silentIdToken();

  /// Forgets the chosen account, so the next sign-in asks again.
  Future<void> forget();
}

/// Why no ID token came back.
enum GoogleSignInFailure implements Exception {
  /// The user closed the account picker.
  canceled,

  /// This build has no client ID, or Google refused the app's setup.
  notConfigured,

  /// Anything else, such as no network.
  failed,
}

final googleIdTokensProvider = Provider<GoogleIdTokens>(
  (_) => PluginGoogleIdTokens(
    googleServerClientId,
    defaultTargetPlatform == TargetPlatform.iOS ? googleIosClientId : null,
  ),
);

/// [GoogleIdTokens] through the google_sign_in plugin, which uses Credential
/// Manager on Android.
class PluginGoogleIdTokens implements GoogleIdTokens {
  PluginGoogleIdTokens(this._serverClientId, [this._iosClientId]);

  final String _serverClientId;

  /// The iPhone's own client ID; null on Android, which doesn't need one.
  final String? _iosClientId;
  Future<void>? _initialized;

  @override
  bool get available =>
      _serverClientId.isNotEmpty && (_iosClientId?.isNotEmpty ?? true);

  Future<void> _initialize() => _initialized ??= GoogleSignIn.instance
      .initialize(clientId: _iosClientId, serverClientId: _serverClientId);

  @override
  Future<String> idToken() async {
    if (!available) throw GoogleSignInFailure.notConfigured;
    try {
      await _initialize();
      // A new account object (and token) needs a sign-out first, which also
      // lets the user choose another account.
      await GoogleSignIn.instance.signOut();
      final account = await GoogleSignIn.instance.authenticate();
      final token = account.authentication.idToken;
      if (token == null || token.isEmpty) throw GoogleSignInFailure.failed;
      return token;
    } on GoogleSignInException catch (error) {
      throw switch (error.code) {
        GoogleSignInExceptionCode.canceled ||
        GoogleSignInExceptionCode.interrupted => GoogleSignInFailure.canceled,
        GoogleSignInExceptionCode.clientConfigurationError ||
        GoogleSignInExceptionCode.providerConfigurationError =>
          GoogleSignInFailure.notConfigured,
        _ => GoogleSignInFailure.failed,
      };
    }
  }

  @override
  Future<String?> silentIdToken() async {
    if (!available) return null;
    try {
      await _initialize();
      final account = await GoogleSignIn.instance
          .attemptLightweightAuthentication();
      return account?.authentication.idToken;
    } on Object {
      return null;
    }
  }

  @override
  Future<void> forget() async {
    if (!available) return;
    try {
      await _initialize();
      await GoogleSignIn.instance.signOut();
    } on Object {
      // Nothing to forget, or the plugin isn't there (tests).
    }
  }
}
