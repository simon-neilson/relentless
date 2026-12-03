package app.relentless.common.crypto;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One wrapped copy of an account's data key (SPEC §4.23, FR-KEY-03). Any copy unlocks the key.
 * Rows are added and removed, never changed, apart from when they were last used, which is
 * written by {@link DataKeyCopyRepository#markUsed} alone.
 */
@Entity
@Table(name = "data_key_copy")
class DataKeyCopy extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private KeyCopyKind kind;

    private String label;

    @Column(nullable = false)
    private byte[] wrappedKey;

    @Column(nullable = false)
    private String wrappedBy;

    private String credentialId;

    private UUID sessionId;

    private Instant lastUsedAt;

    protected DataKeyCopy() {}

    DataKeyCopy(
            UUID id,
            UUID userId,
            KeyCopyKind kind,
            String label,
            byte[] wrappedKey,
            String wrappedBy,
            String credentialId,
            UUID sessionId) {
        super(id);
        this.userId = userId;
        this.kind = kind;
        this.label = label;
        this.wrappedKey = wrappedKey.clone();
        this.wrappedBy = wrappedBy;
        this.credentialId = credentialId;
        this.sessionId = sessionId;
    }

    UUID getUserId() {
        return userId;
    }

    KeyCopyKind getKind() {
        return kind;
    }

    String getLabel() {
        return label;
    }

    byte[] getWrappedKey() {
        return wrappedKey.clone();
    }

    String getWrappedBy() {
        return wrappedBy;
    }

    String getCredentialId() {
        return credentialId;
    }

    UUID getSessionId() {
        return sessionId;
    }

    Instant getLastUsedAt() {
        return lastUsedAt;
    }
}
