import 'package:relentless/features/auth/google_id_tokens.dart';

/// Stands in for Credential Manager: hands back [token], or throws [failure].
class FakeGoogleIdTokens implements GoogleIdTokens {
  FakeGoogleIdTokens({this.available = true});

  static const goodToken = 'google-id-token';

  @override
  final bool available;

  String token = goodToken;
  GoogleSignInFailure? failure;
  int asked = 0;

  /// What a silent sign-in hands back: nothing, until a test says so.
  String? silentToken;
  int forgotten = 0;

  @override
  Future<String> idToken() async {
    asked++;
    if (failure case final failure?) throw failure;
    return token;
  }

  @override
  Future<String?> silentIdToken() async => silentToken;

  @override
  Future<void> forget() async => forgotten++;
}
