import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';

/// The words for each consent, shared by the consent screen and Data & privacy.
extension ConsentCopy on ConsentStatusKind {
  String title(AppLocalizations l10n) => switch (this) {
    ConsentStatusKind.terms => l10n.consentTermsTitle,
    ConsentStatusKind.privacy => l10n.consentPrivacyTitle,
    ConsentStatusKind.healthData => l10n.consentHealthTitle,
    ConsentStatusKind.aiProcessing => l10n.consentAiTitle,
  };

  String body(AppLocalizations l10n) => switch (this) {
    ConsentStatusKind.terms => l10n.consentTermsBody,
    ConsentStatusKind.privacy => l10n.consentPrivacyBody,
    ConsentStatusKind.healthData => l10n.consentHealthBody,
    ConsentStatusKind.aiProcessing => l10n.consentAiBody,
  };
}
