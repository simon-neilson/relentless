package app.relentless.history;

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
import jakarta.persistence.Transient;
import java.time.Instant;
import java.util.UUID;

/** A group of changes made together, which can be undone as a unit (FR-HIST-01, FR-HIST-02). */
@Entity
@Table(name = "changeset")
public class Changeset extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ChangeOrigin origin;

    @Sealed("changeset.description")
    private String description;

    private String idempotencyKey;

    private UUID conversationId;

    private UUID undoes;

    private Instant revertedAt;

    private UUID revertedBy;

    /** The next revision's position; only used while the changeset is being recorded. */
    @Transient
    private int nextSeq;

    protected Changeset() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("description", description, 1, 300);
    }

    Changeset(
            UUID id,
            UUID userId,
            ChangeOrigin origin,
            String description,
            String idempotencyKey,
            UUID conversationId,
            UUID undoes) {
        super(id);
        this.userId = userId;
        this.origin = origin;
        this.description = description;
        this.idempotencyKey = idempotencyKey;
        this.conversationId = conversationId;
        this.undoes = undoes;
    }

    public UUID getUserId() {
        return userId;
    }

    public ChangeOrigin getOrigin() {
        return origin;
    }

    public String getDescription() {
        return description;
    }

    void setDescription(String description) {
        this.description = description;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public UUID getConversationId() {
        return conversationId;
    }

    public UUID getUndoes() {
        return undoes;
    }

    public Instant getRevertedAt() {
        return revertedAt;
    }

    public UUID getRevertedBy() {
        return revertedBy;
    }

    void markReverted(Instant at, UUID by) {
        this.revertedAt = at;
        this.revertedBy = by;
    }

    int takeSeq() {
        return nextSeq++;
    }

    /** Carries on recording into a changeset already stored, after its last revision. */
    void continueAt(int seq) {
        this.nextSeq = seq;
    }
}
