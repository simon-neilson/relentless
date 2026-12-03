package app.relentless.sources;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One person's connection to one source in the registry (FR-SRC-02), with their mapping from the
 * source's labels to their own session types (FR-SRC-01). Its {@code token} column is for a
 * service's API (FR-SRC-07), encrypted with {@code FieldCipher}; no source has one yet.
 */
@Entity
@Table(name = "source_connection")
class SourceConnection extends AbstractEntity {

    enum Status {
        CONNECTED,
        FAILING
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    /** Encrypted with the person's key (SPEC FR-KEY-01): their labels name their sessions. */
    @Sealed("source_connection.mapping")
    @Column(nullable = false)
    private String mapping;

    @Column(nullable = false)
    private Instant connectedAt;

    private @Nullable Instant lastSyncedAt;

    private @Nullable String lastError;

    protected SourceConnection() {}

    SourceConnection(UUID id, UUID userId, String source, String mapping, Instant connectedAt) {
        super(id);
        this.userId = userId;
        this.source = source;
        this.status = Status.CONNECTED;
        this.mapping = mapping;
        this.connectedAt = connectedAt;
    }

    String getSource() {
        return source;
    }

    Status getStatus() {
        return status;
    }

    String getMapping() {
        return mapping;
    }

    void setMapping(String mapping) {
        this.mapping = mapping;
    }

    Instant getConnectedAt() {
        return connectedAt;
    }

    @Nullable
    Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    @Nullable
    String getLastError() {
        return lastError;
    }

    /** Records arrived from it. */
    void synced(Instant at) {
        this.status = Status.CONNECTED;
        this.lastSyncedAt = at;
        this.lastError = null;
    }

    /** Reading it failed; {@code error} says why, with no health data in it. */
    void failed(String error) {
        this.status = Status.FAILING;
        this.lastError = error.length() > 500 ? error.substring(0, 500) : error;
    }
}
