package app.relentless.bodyphoto;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;

/**
 * Claude's fat and muscle reading of a body photo, against an earlier one of the same pose or on its
 * own (FR-PHOTO-12), kept so each comparison is paid for once. The reading is encrypted like the
 * figures.
 */
@Entity
@Table(name = "body_photo_analysis")
class KeptBodyPhotoAnalysis extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID photoId;

    /** The earlier photo it's compared with; null when the photo was read on its own. */
    private UUID earlierId;

    @Column(nullable = false)
    private String fingerprint;

    /** {@link BodyPhotoAnalyst.Reading} as JSON, encrypted. */
    @Column(nullable = false)
    private String reading;

    @Column(nullable = false)
    private String model;

    protected KeptBodyPhotoAnalysis() {}

    KeptBodyPhotoAnalysis(
            UUID id, UUID userId, UUID photoId, UUID earlierId, String fingerprint, String reading, String model) {
        super(id);
        this.userId = userId;
        this.photoId = photoId;
        this.earlierId = earlierId;
        this.fingerprint = fingerprint;
        this.reading = reading;
        this.model = model;
    }

    /** Replaces the reading with a fresh one, for a pair whose inputs changed. */
    void replace(String fingerprint, String reading, String model) {
        this.fingerprint = fingerprint;
        this.reading = reading;
        this.model = model;
    }

    UUID getUserId() {
        return userId;
    }

    UUID getPhotoId() {
        return photoId;
    }

    UUID getEarlierId() {
        return earlierId;
    }

    String getFingerprint() {
        return fingerprint;
    }

    String getReading() {
        return reading;
    }

    String getModel() {
        return model;
    }
}
