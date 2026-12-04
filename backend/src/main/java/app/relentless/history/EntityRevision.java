package app.relentless.history;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One entity's state before and after a changeset. Never changed once written, except to encrypt a
 * state still waiting to be (FR-KEY-14), and when a later sync in the same day's sync changeset
 * changes the entity again: then its after-state moves on (D68).
 */
@Entity
@Table(name = "entity_revision")
public class EntityRevision extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID changesetId;

    @Column(nullable = false)
    private int seq;

    @Column(nullable = false)
    private String entityType;

    @Column(nullable = false)
    private UUID entityId;

    private LocalDate occurredOnBefore;

    private LocalDate occurredOnAfter;

    // The entity's state as JSON, encrypted with the person's key like the entity itself (FR-KEY-01).

    @Sealed("entity_revision.before")
    private String before;

    @Sealed("entity_revision.after")
    private String after;

    protected EntityRevision() {}

    EntityRevision(
            UUID id,
            UUID userId,
            UUID changesetId,
            int seq,
            String entityType,
            UUID entityId,
            LocalDate occurredOnBefore,
            LocalDate occurredOnAfter,
            String before,
            String after) {
        super(id);
        this.userId = userId;
        this.changesetId = changesetId;
        this.seq = seq;
        this.entityType = entityType;
        this.entityId = entityId;
        this.occurredOnBefore = occurredOnBefore;
        this.occurredOnAfter = occurredOnAfter;
        this.before = before;
        this.after = after;
    }

    public UUID getChangesetId() {
        return changesetId;
    }

    public int getSeq() {
        return seq;
    }

    public String getEntityType() {
        return entityType;
    }

    public UUID getEntityId() {
        return entityId;
    }

    public LocalDate getOccurredOnBefore() {
        return occurredOnBefore;
    }

    public LocalDate getOccurredOnAfter() {
        return occurredOnAfter;
    }

    public String getBefore() {
        return before;
    }

    public String getAfter() {
        return after;
    }
}
