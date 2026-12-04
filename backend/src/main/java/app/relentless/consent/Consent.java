package app.relentless.consent;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** One grant of a consent at a document version. Withdrawal stamps the row; history is kept. */
@Entity
@Table(name = "consent")
public class Consent extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ConsentKind kind;

    @Column(nullable = false)
    private int version;

    @Column(nullable = false)
    private Instant grantedAt;

    private Instant withdrawnAt;

    /** For {@link ConsentKind#SHARE}: the share it's for (SPEC FR-SHR-03). */
    private UUID shareId;

    protected Consent() {}

    Consent(UUID id, UUID userId, ConsentKind kind, int version, Instant grantedAt) {
        super(id);
        this.userId = userId;
        this.kind = kind;
        this.version = version;
        this.grantedAt = grantedAt;
    }

    public UUID getUserId() {
        return userId;
    }

    public ConsentKind getKind() {
        return kind;
    }

    public int getVersion() {
        return version;
    }

    public Instant getGrantedAt() {
        return grantedAt;
    }

    public Instant getWithdrawnAt() {
        return withdrawnAt;
    }

    public UUID getShareId() {
        return shareId;
    }

    public boolean isActive() {
        return withdrawnAt == null;
    }

    static Consent forShare(UUID id, UUID userId, UUID shareId, int version, Instant grantedAt) {
        Consent consent = new Consent(id, userId, ConsentKind.SHARE, version, grantedAt);
        consent.shareId = shareId;
        return consent;
    }

    void withdraw(Instant now) {
        if (withdrawnAt == null) {
            withdrawnAt = now;
        }
    }
}
