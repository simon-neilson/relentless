import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../api/api_problem.dart';
import '../../api/api_providers.dart';
import '../../api/generated/relentless_api.dart';
import 'demo_account.dart';
import 'google_id_tokens.dart';

/// Whether the signed-in account still has to be linked to a Google account:
/// the one-time step for accounts made before Google sign-in (FR-ACC-01), whose
/// only way in is a password. An account that signs in with Microsoft or Apple
/// is never asked (D59). The router shows the linking screen while this is
/// true.
final googleLinkNeededProvider = NotifierProvider<GoogleLinkNeeded, bool>(
  GoogleLinkNeeded.new,
);

class GoogleLinkNeeded extends Notifier<bool> {
  @override
  bool build() => false;

  /// Asks the server. A build without Google sign-in never asks to link, and
  /// nor does a demo account, which can't be linked (FR-ACC-12).
  Future<void> refresh() async {
    if (!ref.read(googleIdTokensProvider).available ||
        ref.read(demoAccountProvider)) {
      state = false;
      return;
    }
    final methods = await ref.read(apiProvider).auth.getAuthMethods();
    state =
        methods.google == false &&
        methods.apple != true &&
        methods.microsoft != true;
  }

  /// Links the account to the Google account the user picks. From then on
  /// Google is the only way in. Throws [GoogleSignInFailure] or [ApiProblem].
  Future<void> link() async {
    final idToken = await ref.read(googleIdTokensProvider).idToken();
    try {
      await ref
          .read(apiProvider)
          .auth
          .postAuthGoogleLink(body: GoogleLinkRequest(idToken: idToken));
    } on Object catch (error) {
      throw ApiProblem.from(error);
    }
    state = false;
  }

  /// "Not now": asked again the next time the app starts.
  void later() => state = false;

  /// Signed out.
  void forget() => state = false;
}
