import '../../api/generated/relentless_api.dart';
import '../../l10n/app_localizations.dart';

/// The words for each consent, shared by the consent screen and Data & privacy.
extension ConsentCopy on ConsentStatusKind {
  String title(AppLocalizations l10n) => switch (this) {
    ConsentStatusKind.terms => l10n.consentTermsTitle,
    ConsentStatusKind.privacy => l10n.consentPrivacyTitle,
    ConsentStatusKind.healthData => l10n.consentHealthTitle,
    ConsentStatusKind.aiProcessing => l10n.consentAiTitle,
    // Asked for in Body photos, never listed with the first-run consents.
    ConsentStatusKind.bodyPhotos => l10n.bodyPhotoConsentTitle,
    // Asked for in Your own AI, naming the provider (FR-OWN-08).
    ConsentStatusKind.ownAi => l10n.ownAiTitle,
  };

  String body(AppLocalizations l10n) => switch (this) {
    ConsentStatusKind.terms => l10n.consentTermsBody,
    ConsentStatusKind.privacy => l10n.consentPrivacyBody,
    ConsentStatusKind.healthData => l10n.consentHealthBody,
    ConsentStatusKind.aiProcessing => l10n.consentAiBody,
    ConsentStatusKind.bodyPhotos => l10n.bodyPhotoConsentKept,
    ConsentStatusKind.ownAi => l10n.ownAiConsentListed,
  };
}
