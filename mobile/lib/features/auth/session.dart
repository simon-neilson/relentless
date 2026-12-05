import 'package:dio/dio.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_config.dart';
import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import '../../core/device_timezone.dart';
import '../consent/consents_complete.dart';
import '../key/device_key.dart';
import '../lock/app_lock.dart';
import '../lock/app_lock_settings.dart';
import '../profile/profile_setup.dart';
import '../setup/setup_step.dart';
import '../shell/goals_layout.dart';
import '../sharing/manager_only.dart';
import '../train/effort.dart';
import '../train/session_notice_controller.dart';
import '../train/watch_link.dart';
import 'account_data.dart';
import 'account_scope.dart';
import 'apple_sign_in.dart';
import 'browser_sign_in.dart';
import 'demo_account.dart';
import 'google_id_tokens.dart';
import 'google_link.dart';
import 'token_store.dart';
import '../coach/section_drafts.dart';
import '../iphone/ios_preview.dart';

enum SessionStatus { signedOut, signedIn }

/// Whether someone is signed in on this phone, and the ways in and out
/// (FR-ACC-01, FR-ACC-02): Google, Microsoft or Apple (D59), or a password for
/// an account made before Google sign-in until it's linked. The router follows
/// this.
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
    if (usable) {
      // A phone signed in before it noted whose data it holds.
      await ref
          .read(accountDataProvider)
          .noteIfUnknown(accountOf(tokens.accessToken));
    }
    state = usable ? SessionStatus.signedIn : SessionStatus.signedOut;
    if (usable) {
      ref.read(googleLinkNeededProvider.notifier).refresh().ignore();
    } else {
      _signInSilently().ignore();
    }
  }

  /// Signs in with the Google account the user picks. With [inviteCode],
  /// a Google account with no Relentless account gets one. Without it, that
  /// is refused with status 403 ([needsInvite]). Throws [GoogleSignInFailure]
  /// or [ApiProblem].
  Future<void> signInWithGoogle({
    required String timezone,
    String? inviteCode,
    String? preferredName,
  }) async {
    final idToken = await ref.read(googleIdTokensProvider).idToken();
    final response = await _call(
      () => _api.auth.postAuthGoogle(
        body: GoogleSignInRequest(
          idToken: idToken,
          inviteCode: inviteCode,
          timezone: timezone,
          preferredName: preferredName,
        ),
      ),
    );
    await _begin(response);
  }

  /// Signs in with Microsoft, or with Apple, through the browser (D59); on an
  /// iPhone, Apple is through Apple's own sheet instead (FR-IOS-02). As
  /// with Google, [inviteCode] makes an account for an identity with none;
  /// without it that is refused with status 403. Throws
  /// [BrowserSignInFailure] or [ApiProblem].
  Future<void> signInWithBrowser(
    BrowserProvider provider, {
    required String timezone,
    String? inviteCode,
    String? preferredName,
  }) async {
    if (provider == BrowserProvider.apple &&
        appleOnThisPhone(await _providers())) {
      return _signInWithAppleSheet(
        timezone: timezone,
        inviteCode: inviteCode,
        preferredName: preferredName,
      );
    }
    final ticket = await ref.read(browserSignInProvider).ticket(provider);
    final response = await _call(
      () => _api.auth.postAuthBrowserSignIn(
        body: BrowserSignInRequest(
          ticket: ticket.ticket,
          verifier: ticket.verifier,
          inviteCode: inviteCode,
          timezone: timezone,
          preferredName: preferredName,
        ),
      ),
    );
    await _begin(response);
  }

  /// Sign in with Apple through Apple's own sheet, on iPhone (FR-IOS-02).
  /// Apple gives the person's name only the first time; it's offered as the
  /// preferred name when none was typed (FR-ACC-04), and not kept otherwise.
  Future<void> _signInWithAppleSheet({
    required String timezone,
    String? inviteCode,
    String? preferredName,
  }) async {
    final apple = await ref.read(appleSignInProvider).credential();
    final name = preferredName ?? apple.givenName?.trim();
    final response = await _call(
      () => _api.auth.postAuthApple(
        body: AppleSignInRequest(
          identityToken: apple.identityToken,
          authorizationCode: apple.authorizationCode,
          nonce: apple.nonce,
          inviteCode: inviteCode,
          timezone: timezone,
          preferredName: name == null || name.isEmpty ? null : name,
        ),
      ),
    );
    await _begin(response);
  }

  /// The ways in the server offers, as last fetched.
  Future<SignInProviders?> _providers() async {
    try {
      return await ref.read(signInProvidersProvider.future);
    } on Object {
      return null;
    }
  }

  /// Opens a demo profile's shared account, with no password (FR-ACC-12).
  /// Throws [ApiProblem].
  Future<void> signInToDemo({
    required String profileId,
    required String timezone,
  }) async {
    final response = await _call(
      () => _api.auth.postAuthDemo(
        body: DemoSignInRequest(profileId: profileId, timezone: timezone),
        options: Options(receiveTimeout: ApiConfig.demoReceiveTimeout),
      ),
    );
    await _begin(response, demo: true);
  }

  /// Whether [problem] says the Google account has no Relentless account yet,
  /// so an invite code is needed to make one.
  static bool needsInvite(ApiProblem problem) =>
      problem.kind == ApiProblemKind.refused && problem.status == 403;

  /// Signs in with email and password: only for an account made before
  /// Google sign-in that isn't linked yet. Throws [ApiProblem].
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

  /// The server refused the refresh token, so the session is over. Google
  /// usually signs the user straight back in, without asking: the app starts
  /// afresh and its start-up does that.
  void ended() => _end(forgetGoogle: false).ignore();

  /// Signs in with the Google account used before, if Google can vouch for it
  /// without showing anything. Whether it worked; it never throws.
  Future<bool> _signInSilently() async {
    final google = ref.read(googleIdTokensProvider);
    if (!google.available) return false;
    try {
      final idToken = await google.silentIdToken();
      if (idToken == null) return false;
      final String timezone;
      try {
        timezone = await ref.read(deviceTimezoneProvider.future);
      } on Object {
        return false;
      }
      final response = await _api.auth.postAuthGoogle(
        body: GoogleSignInRequest(idToken: idToken, timezone: timezone),
      );
      if (state == SessionStatus.signedIn) return true;
      await _begin(response);
      return true;
    } on Object {
      return false;
    }
  }

  Future<TokenResponse> _call(Future<TokenResponse> Function() request) async {
    try {
      return await request();
    } on Object catch (error) {
      throw ApiProblem.from(error);
    }
  }

  Future<void> _begin(TokenResponse response, {bool demo = false}) async {
    // Whatever the phone holds of another account goes before this one's
    // tokens are kept, so none of it is shown, or sent, as this account.
    await ref
        .read(accountDataProvider)
        .claimFor(accountOf(response.accessToken));
    await ref.read(demoAccountProvider.notifier).set(demo);
    await _tokens.write(AuthTokens.fromResponse(response, now: DateTime.now()));
    // Learn where onboarding stands and how the lock is set before moving on.
    // If any of these fails, the onboarding screens and the next start-up try
    // again. Which consents count depends on whether a manager is here only
    // for their people (FR-SHR-01), so that's asked first.
    await ref.read(managerOnlyProvider.notifier).refresh().catchError((_) {});
    await Future.wait([
      ref.read(consentsCompleteProvider.notifier).refresh().catchError((_) {}),
      ref.read(profileSetupDoneProvider.notifier).refresh().catchError((_) {}),
      ref.read(appLockSettingsProvider.notifier).sync().catchError((_) {}),
      ref.read(goalsLayoutProvider.notifier).sync().catchError((_) {}),
      ref.read(effortScaleProvider.notifier).sync().catchError((_) {}),
      ref.read(watchEnabledProvider.notifier).sync().catchError((_) {}),
      ref.read(iosPreviewProvider.notifier).sync().catchError((_) {}),
      ref.read(googleLinkNeededProvider.notifier).refresh().catchError((_) {}),
    ]);
    state = SessionStatus.signedIn;
  }

  /// Ends the session on the phone. Every copy of the account's screens is
  /// forgotten, and the app starts afresh, so whoever signs in next starts at
  /// home with nothing of this account's in memory or on screen. Work not yet
  /// sent stays for this account only ([AccountData]).
  Future<void> _end({bool forgetGoogle = true}) async {
    await _tokens.clear();
    // The session's notification would go on showing the workout.
    ref.read(sessionNoticeProvider).stop();
    // The server removes this phone's copy of the key with its session.
    await ref.read(deviceKeyStoreProvider).clear();
    ref.read(keyLockProvider.notifier).unlocked();
    await ref.read(demoAccountProvider.notifier).set(false);
    await ref.read(sectionDraftStoreProvider).clearAll();
    await ref.read(consentsCompleteProvider.notifier).forget();
    await ref.read(managerOnlyProvider.notifier).forget();
    await ref.read(profileSetupDoneProvider.notifier).forget();
    await ref.read(setupStepProvider.notifier).forget();
    ref.read(appLockProvider.notifier).release();
    ref.read(googleLinkNeededProvider.notifier).forget();
    // Signing out on purpose forgets the Google account too, so the next
    // sign-in asks which one. A session the server ended doesn't.
    if (forgetGoogle) await ref.read(googleIdTokensProvider).forget();
    // The screens' copies are this account's: the next one starts clean.
    await ref.read(accountDataProvider).forgetCopies();
    state = SessionStatus.signedOut;
    ref.read(accountRestartProvider)();
  }
}
