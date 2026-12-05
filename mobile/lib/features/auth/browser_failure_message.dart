import '../../l10n/app_localizations.dart';
import 'browser_sign_in.dart';

/// What to tell the user when no ticket came back from the browser, or
/// nothing if they cancelled themselves.
String? browserFailureMessage(
  BrowserSignInFailure failure,
  AppLocalizations l10n,
) => switch (failure) {
  BrowserSignInFailure.canceled => null,
  BrowserSignInFailure.notConfigured => l10n.browserSignInNotConfigured,
  BrowserSignInFailure.tooMany => l10n.browserSignInTooMany,
  BrowserSignInFailure.failed => l10n.browserSignInFailed,
};
