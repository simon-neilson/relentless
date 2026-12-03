package app.relentless.training;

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
import java.util.UUID;

/** A record a finished session set (FR-TRN-13). */
@Entity
@Table(name = "personal_record")
public class PersonalRecord extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sessionId;

    private UUID exerciseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RecordKind kind;

    // Encrypted with the person's key (SPEC FR-KEY-01).

    @Sealed("personal_record.value")
    @Column(nullable = false)
    private BigDecimal value;

    @Sealed("personal_record.at_load")
    private BigDecimal atLoad;

    @Sealed("personal_record.previous_value")
    private BigDecimal previousValue;

    private UUID setEntryId;

    @Column(nullable = false)
    private Instant achievedAt;

    protected PersonalRecord() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.required("value", value);
    }

    PersonalRecord(
            UUID id,
            UUID userId,
            UUID sessionId,
            UUID exerciseId,
            RecordKind kind,
            BigDecimal value,
            BigDecimal atLoad,
            BigDecimal previousValue,
            UUID setEntryId,
            Instant achievedAt) {
        super(id);
        this.userId = userId;
        this.sessionId = sessionId;
        this.exerciseId = exerciseId;
        this.kind = kind;
        this.value = ValueChecks.scaled(value, 2);
        this.atLoad = ValueChecks.scaled(atLoad, 2);
        this.previousValue = ValueChecks.scaled(previousValue, 2);
        this.setEntryId = setEntryId;
        this.achievedAt = achievedAt;
    }

    public UUID getSessionId() {
        return sessionId;
    }

    public UUID getExerciseId() {
        return exerciseId;
    }

    public RecordKind getKind() {
        return kind;
    }

    public BigDecimal getValue() {
        return value;
    }

    public BigDecimal getAtLoad() {
        return atLoad;
    }

    public BigDecimal getPreviousValue() {
        return previousValue;
    }

    public UUID getSetEntryId() {
        return setEntryId;
    }

    public Instant getAchievedAt() {
        return achievedAt;
    }
}
