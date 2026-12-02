package app.relentless.auth;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * One issued refresh token, stored as a hash. All tokens from one sign-in share a family id, which
 * is also the session id carried in access tokens.
 */
@Entity
@Table(name = "refresh_token")
class RefreshToken extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private byte[] tokenHash;

    @Column(nullable = false)
    private UUID familyId;

    @Column(nullable = false)
    private Instant expiresAt;

    private Instant revokedAt;

    @Column(nullable = false)
    private String client = SessionKind.APP.client();

    @Column(nullable = false)
    private boolean browserSession;

    /** What signed in, such as "Chrome on macOS" for the web, or null for the phone app (FR-WEB-04). */
    private String clientLabel;

    protected RefreshToken() {}

    RefreshToken(
            UUID id, UUID userId, byte[] tokenHash, UUID familyId, Instant expiresAt, SessionKind kind, String device) {
        super(id);
        this.userId = userId;
        this.tokenHash = tokenHash.clone();
        this.familyId = familyId;
        this.expiresAt = expiresAt;
        this.client = kind.client();
        this.browserSession = kind.browserSession();
        this.clientLabel = device;
    }

    /** What the session is for: the phone app, or the web client and how its cookie is kept. */
    SessionKind kind() {
        return new SessionKind(client, browserSession);
    }

    String getDevice() {
        return clientLabel;
    }

    UUID getUserId() {
        return userId;
    }

    UUID getFamilyId() {
        return familyId;
    }

    Instant getExpiresAt() {
        return expiresAt;
    }

    boolean isRevoked() {
        return revokedAt != null;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    void revoke(Instant now) {
        if (revokedAt == null) {
            revokedAt = now;
        }
    }
}
