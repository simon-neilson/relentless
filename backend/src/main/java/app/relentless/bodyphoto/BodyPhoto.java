package app.relentless.bodyphoto;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A body progress photo (SPEC §4.17): the processed image and its figures, both encrypted, plus the
 * details a Log entry has. The original photo is never stored.
 */
@Entity
@Table(name = "body_photo")
class BodyPhoto extends AbstractEntity {

    /**
     * Everything the history keeps about a photo (FR-PHOTO-07). Never the image or the figures: undo
     * and revert move a photo's details, and deleting or restoring it, but the image stays where it is.
     */
    record State(
            LocalDate occurredOn,
            Instant occurredAt,
            BodyPose pose,
            String note,
            Instant deletedAt,
            Instant purgedAt) {}

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate occurredOn;

    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BodyPose pose;

    /** Encrypted with the person's key (SPEC FR-KEY-01). The pose is a kind and stays readable. */
    @Sealed("body_photo.note")
    private String note;

    /** The processed PNG, encrypted ({@code FieldCipher#encryptBytes}). Null once purged. */
    private byte[] image;

    /** {@link BodyFigures} as JSON, encrypted. Null once purged. */
    private String figures;

    private Instant purgedAt;
    private Instant deletedAt;

    protected BodyPhoto() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("note", note, 0, 500);
    }

    BodyPhoto(UUID id, UUID userId, State state, byte[] image, String figures) {
        super(id);
        this.userId = userId;
        this.image = image;
        this.figures = figures;
        apply(state);
    }

    State state() {
        return new State(occurredOn, occurredAt, pose, note, deletedAt, purgedAt);
    }

    /** Applies a state from the history. A purged photo stays purged: its image is gone for good. */
    void apply(State s) {
        occurredOn = s.occurredOn();
        occurredAt = s.occurredAt();
        pose = s.pose();
        note = s.note();
        deletedAt = s.deletedAt();
        if (purgedAt == null) {
            purgedAt = s.purgedAt();
        }
        if (purgedAt != null) {
            image = null;
            figures = null;
            if (deletedAt == null) {
                deletedAt = purgedAt;
            }
        }
    }

    /** Erases the image and figures for good (FR-PHOTO-07). */
    void purge(Instant at) {
        image = null;
        figures = null;
        purgedAt = at;
        if (deletedAt == null) {
            deletedAt = at;
        }
    }

    UUID getUserId() {
        return userId;
    }

    LocalDate getOccurredOn() {
        return occurredOn;
    }

    Instant getOccurredAt() {
        return occurredAt;
    }

    BodyPose getPose() {
        return pose;
    }

    String getNote() {
        return note;
    }

    byte[] getImage() {
        return image;
    }

    String getFigures() {
        return figures;
    }

    Instant getDeletedAt() {
        return deletedAt;
    }

    Instant getPurgedAt() {
        return purgedAt;
    }

    boolean isDeleted() {
        return deletedAt != null;
    }

    boolean isPurged() {
        return purgedAt != null;
    }
}
