import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../consent/consents_complete.dart';
import '../lock/app_lock.dart';
import '../lock/app_lock_settings.dart';
import '../profile/profile_setup.dart';
import 'token_store.dart';
import '../coach/section_drafts.dart';

enum SessionStatus { signedOut, signedIn }

/// Whether someone is signed in on this phone, and the ways in and out
/// (FR-ACC-01, FR-ACC-02). The router follows this.
final sessionProvider = NotifierProvider<SessionController, SessionStatus>(
  SessionController.new,
);

class SessionController extends Notifier<SessionStatus> {
  @override
  SessionStatus build() => SessionStatus.signedOut;

  TokenStore get _tokens => ref.read(tokenStoreProvider);
  RelentlessApi get _api => ref.read(apiProvider);

  /// At start-up: signed in if the phone holds a refresh token that hasn't expired.
  Future<void> restore() async {
    final tokens = await _tokens.read();
    final usable =
        tokens != null && tokens.refreshExpiresAt.isAfter(DateTime.now());
    state = usable ? SessionStatus.signedIn : SessionStatus.signedOut;
  }

  /// Creates an account with an invite code, and signs in. Throws [ApiProblem].
  Future<void> register({
    required String inviteCode,
    required String email,
    required String password,
    required String timezone,
    String? preferredName,
  }) async {
    final response = await _call(
      () => _api.auth.postAuthRegister(
        body: RegisterRequest(
          inviteCode: inviteCode,
          email: email,
          password: password,
          timezone: timezone,
          preferredName: preferredName,
        ),
      ),
    );
    await _begin(response);
  }

  /// Signs in with email and password. Throws [ApiProblem].
  Future<void> signIn({required String email, required String password}) async {
    final response = await _call(
      () => _api.auth.postAuthLogin(
        body: LoginRequest(email: email, password: password),
      ),
    );
    await _begin(response);
  }

  /// Signs out. The server revokes the tokens if it can be reached; the phone
  /// forgets them either way.
  Future<void> signOut() async {
    final tokens = await _tokens.read();
    if (tokens != null) {
      try {
        await _api.auth
            .postAuthLogout(
              body: RefreshTokenRequest(refreshToken: tokens.refreshToken),
            )
            .timeout(const Duration(seconds: 5));
      } on Object {
        // Offline or already revoked. The refresh token expires on its own.
      }
    }
    await _end();
  }

  /// The account was deleted, and its tokens with it (FR-DATA-03): only the
  /// phone is left to clear.
  Future<void> accountDeleted() => _end();

  /// The server refused the refresh token, so the session is over.
  void ended() => _end().ignore();

  Future<TokenResponse> _call(Future<TokenResponse> Function() request) async {
    try {
      return await request();
    } on Object catch (error) {
      throw ApiProblem.from(error);
    }
  }

  Future<void> _begin(TokenResponse response) async {
    await _tokens.write(AuthTokens.fromResponse(response, now: DateTime.now()));
    // Learn where onboarding stands and how the lock is set before moving on.
    // If any of these fails, the onboarding screens and the next start-up try
    // again.
    await Future.wait([
      ref.read(consentsCompleteProvider.notifier).refresh().catchError((_) {}),
      ref.read(profileSetupDoneProvider.notifier).refresh().catchError((_) {}),
      ref.read(appLockSettingsProvider.notifier).sync().catchError((_) {}),
    ]);
    state = SessionStatus.signedIn;
  }

  Future<void> _end() async {
    await _tokens.clear();
    await ref.read(sectionDraftStoreProvider).clearAll();
    await ref.read(consentsCompleteProvider.notifier).forget();
    await ref.read(profileSetupDoneProvider.notifier).forget();
    ref.read(appLockProvider.notifier).release();
    state = SessionStatus.signedOut;
  }
}
