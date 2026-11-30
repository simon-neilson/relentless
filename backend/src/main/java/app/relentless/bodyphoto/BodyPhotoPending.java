package app.relentless.bodyphoto;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A processed photo waiting for Save (FR-PHOTO-03): its image and figures, encrypted as a saved
 * photo's are. Held in the database rather than memory, so any server instance can save it.
 */
@Entity
@Table(name = "body_photo_pending")
class BodyPhotoPending extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private byte[] image;

    @Column(nullable = false)
    private String figures;

    @Column(nullable = false)
    private Instant expiresAt;

    protected BodyPhotoPending() {}

    BodyPhotoPending(UUID token, UUID userId, byte[] image, String figures, Instant expiresAt) {
        super(token);
        this.userId = userId;
        this.image = image;
        this.figures = figures;
        this.expiresAt = expiresAt;
    }

    UUID getUserId() {
        return userId;
    }

    byte[] getImage() {
        return image;
    }

    String getFigures() {
        return figures;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }
}
