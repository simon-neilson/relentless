import '../../l10n/app_localizations.dart';
import 'google_id_tokens.dart';

/// What to tell the user when no Google ID token came back, or nothing if
/// they closed the account picker themselves.
String? googleFailureMessage(
  GoogleSignInFailure failure,
  AppLocalizations l10n,
) => switch (failure) {
  GoogleSignInFailure.canceled => null,
  GoogleSignInFailure.notConfigured => l10n.googleNotConfigured,
  GoogleSignInFailure.failed => l10n.googleFailed,
};
