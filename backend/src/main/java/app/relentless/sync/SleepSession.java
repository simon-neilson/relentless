package app.relentless.sync;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A night's sleep from Health Connect, with its stages. */
@Entity
@Table(name = "sleep_session")
public class SleepSession extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate occurredOn;

    @Column(nullable = false)
    private Instant startAt;

    @Column(nullable = false)
    private Instant endAt;

    /** JSON: [{"stage", "startAt", "endAt"}], in time order. */
    @Sealed("sleep_session.stages")
    private String stages;

    @Column(nullable = false)
    private String source;

    private @Nullable String dataOrigin;

    @Sealed("sleep_session.device")
    private @Nullable String device;

    @Column(nullable = false)
    private String externalId;

    protected SleepSession() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.required("sleep stages", stages);
        ValueChecks.text("device", device, 0, 200);
    }

    SleepSession(UUID userId, String source, String externalId) {
        this(UUID.randomUUID(), userId, source, externalId);
    }

    /** @param source the hub it came through, {@link Hub#id()} */
    SleepSession(UUID id, UUID userId, String source, String externalId) {
        super(id);
        this.userId = userId;
        this.externalId = externalId;
        this.source = source;
    }

    void set(
            LocalDate occurredOn,
            Instant startAt,
            Instant endAt,
            String stagesJson,
            @Nullable String dataOrigin,
            @Nullable String device) {
        this.occurredOn = occurredOn;
        this.startAt = startAt;
        this.endAt = endAt;
        this.stages = stagesJson;
        this.dataOrigin = dataOrigin;
        this.device = device;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getOccurredOn() {
        return occurredOn;
    }

    public Instant getStartAt() {
        return startAt;
    }

    public Instant getEndAt() {
        return endAt;
    }

    public String getStages() {
        return stages;
    }

    public String getSource() {
        return source;
    }

    public @Nullable String getDataOrigin() {
        return dataOrigin;
    }

    public @Nullable String getDevice() {
        return device;
    }

    public String getExternalId() {
        return externalId;
    }
}
