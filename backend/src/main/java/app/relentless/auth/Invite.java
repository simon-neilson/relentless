package app.relentless.auth;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A single-use invite code (FR-ACC-01), stored as a hash. */
@Entity
@Table(name = "invite")
class Invite extends AbstractEntity {

    @Column(nullable = false)
    private byte[] codeHash;

    private UUID createdBy;

    @Column(nullable = false)
    private Instant expiresAt;

    private UUID usedBy;

    private Instant usedAt;

    /** A manager invite makes the account that uses it a manager (SPEC FR-SHR-01). */
    @Column(nullable = false)
    private boolean manager;

    protected Invite() {}

    Invite(UUID id, byte[] codeHash, UUID createdBy, Instant expiresAt, boolean manager) {
        super(id);
        this.manager = manager;
        this.codeHash = codeHash.clone();
        this.createdBy = createdBy;
        this.expiresAt = expiresAt;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }

    boolean isRedeemable(Instant now) {
        return usedBy == null && now.isBefore(expiresAt);
    }

    void redeem(UUID userId, Instant now) {
        if (!isRedeemable(now)) {
            throw new IllegalStateException("Invite can't be redeemed");
        }
        this.usedBy = userId;
        this.usedAt = now;
    }
}
