import 'dart:convert';
import 'dart:math';

import 'package:crypto/crypto.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_web_auth_2/flutter_web_auth_2.dart';

import '../../api/api_config.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import 'apple_sign_in.dart';

/// The providers signed in to through the browser (D59): Microsoft, and Apple,
/// which has no sign-in sheet on Android. Named as the API's paths name them.
enum BrowserProvider { microsoft, apple }

/// What came back from the browser: a ticket the server sealed, and the
/// verifier only this phone knows, which the server wants with it.
typedef BrowserTicket = ({String ticket, String verifier});

/// Why no ticket came back.
enum BrowserSignInFailure implements Exception {
  /// The person closed the browser, or cancelled at the provider.
  canceled,

  /// The server doesn't have this provider set up.
  notConfigured,

  /// Too many tries from this address for now.
  tooMany,

  /// Anything else, such as no network.
  failed,
}

/// The custom address the server sends the browser back to
/// (`relentless.auth.browser.app-return-url`), caught by the activity in
/// AndroidManifest.xml.
const browserReturnScheme = 'relentless-auth';

/// Signs in through the browser. Tests override [browserSignInProvider].
abstract interface class BrowserSignIn {
  /// Opens the provider's sign-in in a browser tab, and returns the ticket
  /// once the person is back. Throws [BrowserSignInFailure].
  Future<BrowserTicket> ticket(BrowserProvider provider);
}

final browserSignInProvider = Provider<BrowserSignIn>(
  (_) => PluginBrowserSignIn(ApiConfig.baseUrl),
);

/// Which ways in the server offers, so a button shows only once its provider is
/// set up. None if the server can't be reached.
final signInProvidersProvider = FutureProvider<SignInProviders>((ref) async {
  try {
    return await ref.read(apiProvider).auth.getAuthProviders();
  } on Object {
    return const SignInProviders(
      apple: false,
      appleInBrowser: false,
      google: false,
      microsoft: false,
    );
  }
});

/// Whether [provider] can be offered, from what the server said. Apple can be
/// through the browser, or on an iPhone through Apple's own sheet.
bool browserProviderAvailable(
  SignInProviders? providers,
  BrowserProvider provider, {
  TargetPlatform? platform,
}) => switch (provider) {
  BrowserProvider.microsoft => providers?.microsoft ?? false,
  BrowserProvider.apple =>
    (providers?.appleInBrowser ?? false) ||
        appleOnThisPhone(providers, platform: platform),
};

/// [BrowserSignIn] through a Custom Tab, with flutter_web_auth_2.
class PluginBrowserSignIn implements BrowserSignIn {
  PluginBrowserSignIn(this._baseUrl);

  final String _baseUrl;

  @override
  Future<BrowserTicket> ticket(BrowserProvider provider) async {
    final verifier = newVerifier();
    final start = Uri.parse(_baseUrl).replace(
      path: '/api/v1/auth/browser/${provider.name}/start',
      queryParameters: {'client': 'app', 'challenge': challengeOf(verifier)},
    );
    final String result;
    try {
      result = await FlutterWebAuth2.authenticate(
        url: start.toString(),
        callbackUrlScheme: browserReturnScheme,
      );
    } on PlatformException catch (error) {
      throw error.code == 'CANCELED'
          ? BrowserSignInFailure.canceled
          : BrowserSignInFailure.failed;
    }
    return (ticket: ticketFrom(result), verifier: verifier);
  }

  /// The ticket in the address the browser came back to. Throws
  /// [BrowserSignInFailure] for the errors the server sends instead.
  static String ticketFrom(String returned) {
    final query = Uri.parse(returned).queryParameters;
    final ticket = query['ticket'];
    if (ticket != null && ticket.isNotEmpty) return ticket;
    throw switch (query['error']) {
      'cancelled' => BrowserSignInFailure.canceled,
      'unavailable' => BrowserSignInFailure.notConfigured,
      'too-many' => BrowserSignInFailure.tooMany,
      _ => BrowserSignInFailure.failed,
    };
  }

  /// 32 random bytes, base64url without padding: 43 characters.
  static String newVerifier() {
    final random = Random.secure();
    return _base64Url(List<int>.generate(32, (_) => random.nextInt(256)));
  }

  /// The SHA-256 of [verifier], base64url without padding, as PKCE's S256.
  static String challengeOf(String verifier) =>
      _base64Url(sha256.convert(ascii.encode(verifier)).bytes);

  static String _base64Url(List<int> bytes) =>
      base64Url.encode(bytes).replaceAll('=', '');
}
