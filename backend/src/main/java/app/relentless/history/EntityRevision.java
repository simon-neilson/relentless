package app.relentless.history;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One entity's state before and after a changeset. Never changed once written. */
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

    @JdbcTypeCode(SqlTypes.JSON)
    private String before;

    @JdbcTypeCode(SqlTypes.JSON)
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
