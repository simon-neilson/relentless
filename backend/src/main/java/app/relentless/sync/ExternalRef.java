package app.relentless.sync;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * The dedupe key for one synced record (FR-DEV-04): its Health Connect id, what it became, and the
 * version last seen, so syncing again never makes a duplicate and an unchanged record is skipped.
 */
@Entity
@Table(name = "external_ref")
public class ExternalRef extends AbstractEntity {

    static final String HEALTH_CONNECT = "health_connect";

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

    private @Nullable String device;

    /** A watch exercise session's active kcal; null for other records. */
    private @Nullable BigDecimal activeKcal;

    /** A watch exercise session's total kcal, resting included; null if the device gave none. */
    private @Nullable BigDecimal totalKcal;

    protected ExternalRef() {}

    ExternalRef(UUID userId, String recordType, String externalId) {
        this(userId, HEALTH_CONNECT, recordType, externalId);
    }

    /** A record from a connected source (SPEC §4.21), keyed by the source's own id for it. */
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
        this.activeKcal = kcal == null ? null : BigDecimal.valueOf(kcal);
    }

    public @Nullable BigDecimal getTotalKcal() {
        return totalKcal;
    }

    void setTotalKcal(@Nullable Double kcal) {
        this.totalKcal = kcal == null ? null : BigDecimal.valueOf(kcal);
    }

    /**
     * A watch exercise session's full burn, as a workout counts it (SPEC §5.4): its total, else its
     * active kcal; null with neither.
     */
    public @Nullable BigDecimal getFullKcal() {
        return totalKcal != null ? totalKcal : activeKcal;
    }
}
