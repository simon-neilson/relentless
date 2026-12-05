package app.relentless.bodyphoto;

import app.relentless.bodyphoto.BodyPhotosApi.BodyPhotoConsentView;
import app.relentless.consent.ConsentApi;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Consent to body photos (FR-PHOTO-01): withdrawing it erases every photo for good. */
@Component
class BodyPhotoConsents {

    private static final Logger log = LoggerFactory.getLogger(BodyPhotoService.class);

    private final ConsentService consents;
    private final BodyPhotoRepository photos;
    private final BodyPhotoPendingRepository pending;
    private final KeptBodyPhotoAnalysisRepository analyses;
    private final AuditService audit;
    private final BodyPhotoBasics basics;

    BodyPhotoConsents(
            ConsentService consents,
            BodyPhotoRepository photos,
            BodyPhotoPendingRepository pending,
            KeptBodyPhotoAnalysisRepository analyses,
            AuditService audit,
            BodyPhotoBasics basics) {
        this.consents = consents;
        this.photos = photos;
        this.pending = pending;
        this.analyses = analyses;
        this.audit = audit;
        this.basics = basics;
    }

    BodyPhotoConsentView consent(UUID userId) {
        return consentView(userId);
    }

    BodyPhotoConsentView grantConsent(UUID userId, int version) {
        basics.requireHealthDataConsent(userId);
        consents.grantBound(userId, ConsentKind.BODY_PHOTOS, version);
        return consentView(userId);
    }

    /** Withdraws the consent and erases every body photo for good. */
    BodyPhotoConsentView withdrawConsent(UUID userId) {
        consents.withdrawBound(userId, ConsentKind.BODY_PHOTOS);
        Instant now = basics.now();
        int erased = 0;
        for (BodyPhoto photo : photos.findByUserId(userId)) {
            if (!photo.isPurged()) {
                photo.purge(now);
                erased++;
            }
        }
        pending.deleteAllForUser(userId);
        analyses.deleteAllForUser(userId);
        audit.record(userId, AuditActor.USER, AuditAction.BODY_PHOTOS_ERASED, BodyPhotoService.ENTITY, null);
        log.info("Body photo consent withdrawn; {} photos erased", erased);
        return consentView(userId);
    }

    private BodyPhotoConsentView consentView(UUID userId) {
        ConsentApi.ConsentStatus status = consents.statusBound(userId, ConsentKind.BODY_PHOTOS);
        return new BodyPhotoConsentView(status.current(), status.currentVersion(), status.grantedVersion());
    }
}
