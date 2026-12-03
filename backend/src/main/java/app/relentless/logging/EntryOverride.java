package app.relentless.logging;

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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A manual value that replaces, tops up or excludes a device value (FR-HIST-04). */
@Entity
@Table(name = "override")
class EntryOverride extends AbstractEntity {

    /** Everything the history keeps. */
    record State(
            LocalDate date,
            OverrideMetric metric,
            OverrideMode mode,
            BigDecimal value,
            String reason,
            UUID targetEntryId,
            Instant deletedAt) {

        State {
            value = Numbers.scale(value, 2);
        }
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate date;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OverrideMetric metric;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private OverrideMode mode;

    @Sealed("override.value")
    private BigDecimal value;

    @Sealed("override.reason")
    private String reason;

    private UUID targetEntryId;
    private Instant deletedAt;

    protected EntryOverride() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("reason", reason, 1, 300);
    }

    EntryOverride(UUID id, UUID userId, State state) {
        super(id);
        this.userId = userId;
        apply(state);
    }

    State state() {
        return new State(date, metric, mode, value, reason, targetEntryId, deletedAt);
    }

    void apply(State s) {
        date = s.date();
        metric = s.metric();
        mode = s.mode();
        value = s.value();
        reason = s.reason();
        targetEntryId = s.targetEntryId();
        deletedAt = s.deletedAt();
    }

    boolean isDeleted() {
        return deletedAt != null;
    }

    void markDeleted(Instant at) {
        deletedAt = at;
    }
}
