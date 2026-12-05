import 'package:relentless/features/auth/apple_sign_in.dart';
import 'package:relentless/features/auth/browser_sign_in.dart';

/// Stands in for Apple's own sign-in sheet on iPhone (FR-IOS-02): hands back
/// a made-up token, or throws [failure], and counts how often it was shown.
class FakeAppleSignIn implements AppleSignIn {
  static const goodToken = 'apple-identity-token';
  static const nonce = 'raw-nonce';

  BrowserSignInFailure? failure;
  String? givenName;
  int shown = 0;

  @override
  Future<AppleCredential> credential() async {
    shown++;
    if (failure case final failure?) throw failure;
    return (
      identityToken: goodToken,
      authorizationCode: 'apple-code',
      nonce: nonce,
      givenName: givenName,
    );
  }
}
