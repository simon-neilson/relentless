package app.relentless.sync;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The dedupe key for one synced record (FR-DEV-04): its id in its hub or connected source, what it
 * became, and the version last seen, so syncing again never makes a duplicate and an unchanged record is skipped.
 */
@Entity
@Table(name = "external_ref")
public class ExternalRef extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String source;

    @Column(nullable = false)
    private String recordType;

    @Column(nullable = false)
    private String externalId;

    @Column(nullable = false)
    private String entityType;

    @Column(nullable = false)
    private UUID entityId;

    @Convert(converter = RefLinkConverter.class)
    @Column(nullable = false)
    private RefLink link;

    @Column(nullable = false)
    private String version;

    @Column(nullable = false)
    private Instant recordStartAt;

    @Column(nullable = false)
    private Instant recordEndAt;

    private @Nullable String dataOrigin;

    /** Which device sent it: like the app, where a record came from, not what it holds. */
    private @Nullable String device;

    /** A watch exercise session's active kcal; null for other records. Encrypted (SPEC FR-KEY-01). */
    @Sealed("external_ref.active_kcal")
    private @Nullable BigDecimal activeKcal;

    /** A watch exercise session's total kcal, resting included; null if the device gave none. */
    @Sealed("external_ref.total_kcal")
    private @Nullable BigDecimal totalKcal;

    /**
     * A reading's value as its app recorded it, systolic for blood pressure, so the server can weigh
     * it against another app's (FR-DEV-06, D74); null for other records, and for readings stored
     * before 5 Dec 2026, whose value is on their entry. Encrypted (SPEC FR-KEY-01).
     */
    @Sealed("external_ref.reading_value")
    private @Nullable BigDecimal readingValue;

    /** Diastolic, for blood pressure. Encrypted (SPEC FR-KEY-01). */
    @Sealed("external_ref.reading_value2")
    private @Nullable BigDecimal readingValue2;

    /**
     * A session's record as its app sent it, a workout's or a night's sleep, so one that loses to
     * another app's longer session can count again if that one goes (FR-DEV-06, D74); null for other
     * records, and for sessions stored before 5 Dec 2026. Encrypted (SPEC FR-KEY-01).
     */
    @Sealed("external_ref.held_record")
    private @Nullable String heldRecord;

    protected ExternalRef() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.atLeast("active kcal", activeKcal, 0);
        ValueChecks.atLeast("total kcal", totalKcal, 0);
    }

    /**
     * A record from a hub ({@link Hub#id()}) or a connected source (SPEC §4.21), keyed by its own id
     * there.
     */
    ExternalRef(UUID userId, String source, String recordType, String externalId) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.source = source;
        this.recordType = recordType;
        this.externalId = externalId;
    }

    void point(
            String entityType,
            UUID entityId,
            RefLink link,
            String version,
            Instant start,
            Instant end,
            @Nullable String dataOrigin,
            @Nullable String device) {
        this.entityType = entityType;
        this.entityId = entityId;
        this.link = link;
        this.version = version;
        this.recordStartAt = start;
        this.recordEndAt = end;
        this.dataOrigin = dataOrigin;
        this.device = device;
    }

    /** Points a stored record at another entity, or links it another way, keeping the rest. */
    void relink(RefLink link, UUID entityId) {
        this.link = link;
        this.entityId = entityId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getSource() {
        return source;
    }

    public String getRecordType() {
        return recordType;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getEntityType() {
        return entityType;
    }

    public UUID getEntityId() {
        return entityId;
    }

    public RefLink getLink() {
        return link;
    }

    public String getVersion() {
        return version;
    }

    public Instant getRecordStartAt() {
        return recordStartAt;
    }

    public Instant getRecordEndAt() {
        return recordEndAt;
    }

    public @Nullable String getDataOrigin() {
        return dataOrigin;
    }

    public @Nullable String getDevice() {
        return device;
    }

    public @Nullable BigDecimal getActiveKcal() {
        return activeKcal;
    }

    void setActiveKcal(@Nullable Double kcal) {
        this.activeKcal = kcal == null ? null : ValueChecks.scaled(BigDecimal.valueOf(kcal), 1);
    }

    public @Nullable BigDecimal getTotalKcal() {
        return totalKcal;
    }

    void setTotalKcal(@Nullable Double kcal) {
        this.totalKcal = kcal == null ? null : ValueChecks.scaled(BigDecimal.valueOf(kcal), 1);
    }

    public @Nullable String getHeldRecord() {
        return heldRecord;
    }

    void setHeldRecord(@Nullable String json) {
        this.heldRecord = json;
    }

    public @Nullable BigDecimal getReadingValue() {
        return readingValue;
    }

    public @Nullable BigDecimal getReadingValue2() {
        return readingValue2;
    }

    void setReading(double value, @Nullable Double value2) {
        this.readingValue = BigDecimal.valueOf(value);
        this.readingValue2 = value2 == null ? null : BigDecimal.valueOf(value2);
    }

    /**
     * A watch exercise session's full burn, as a workout counts it (SPEC §5.4): its total, else its
     * active kcal; null with neither.
     */
    public @Nullable BigDecimal getFullKcal() {
        return totalKcal != null ? totalKcal : activeKcal;
    }
}
