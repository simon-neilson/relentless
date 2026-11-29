package app.relentless.sync;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Where syncing stands for one data type, and whether the user has switched it on or off. */
@Entity
@Table(name = "health_sync_state")
public class HealthSyncState extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String recordType;

    /** Null follows the registry's default. */
    private @Nullable Boolean enabled;

    private @Nullable Instant lastSyncedAt;

    private @Nullable String changeToken;

    private @Nullable String lastError;

    private @Nullable Instant lastErrorAt;

    protected HealthSyncState() {}

    HealthSyncState(UUID userId, String recordType) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.recordType = recordType;
    }

    void synced(Instant at, @Nullable String changeToken) {
        this.lastSyncedAt = at;
        if (changeToken != null) {
            this.changeToken = changeToken;
        }
        this.lastError = null;
        this.lastErrorAt = null;
    }

    void failed(Instant at, String errorCode) {
        this.lastError = errorCode;
        this.lastErrorAt = at;
    }

    /** Forgets where syncing had got to, so the next sync reads the history again. */
    void reset() {
        this.lastSyncedAt = null;
        this.changeToken = null;
        this.lastError = null;
        this.lastErrorAt = null;
    }

    void setEnabled(@Nullable Boolean enabled) {
        this.enabled = enabled;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getRecordType() {
        return recordType;
    }

    public @Nullable Boolean getEnabled() {
        return enabled;
    }

    public @Nullable Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public @Nullable String getChangeToken() {
        return changeToken;
    }

    public @Nullable String getLastError() {
        return lastError;
    }

    public @Nullable Instant getLastErrorAt() {
        return lastErrorAt;
    }
}
