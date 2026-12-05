package app.relentless.keys;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A new device waiting for an unlocked one to approve it (SPEC FR-KEY-05). */
@Entity
@Table(name = "key_approval")
class KeyApproval extends AbstractEntity {

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private UUID sessionId;

    @Column(nullable = false, updatable = false)
    private String label;

    @Column(nullable = false, updatable = false)
    private byte[] codeHash;

    @Column(nullable = false, updatable = false)
    private byte[] publicKey;

    private byte[] sealed;

    @Column(nullable = false)
    private int wrongCodes;

    @Column(nullable = false, updatable = false)
    private Instant expiresAt;

    protected KeyApproval() {}

    KeyApproval(
            UUID id, UUID userId, UUID sessionId, String label, byte[] codeHash, byte[] publicKey, Instant expiresAt) {
        super(id);
        this.userId = userId;
        this.sessionId = sessionId;
        this.label = label;
        this.codeHash = codeHash.clone();
        this.publicKey = publicKey.clone();
        this.expiresAt = expiresAt;
    }

    UUID getSessionId() {
        return sessionId;
    }

    String getLabel() {
        return label;
    }

    byte[] getCodeHash() {
        return codeHash.clone();
    }

    byte[] getPublicKey() {
        return publicKey.clone();
    }

    byte[] getSealed() {
        return sealed == null ? null : sealed.clone();
    }

    void setSealed(byte[] sealed) {
        this.sealed = sealed.clone();
    }

    int getWrongCodes() {
        return wrongCodes;
    }

    void wrongCode() {
        wrongCodes++;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }
}
