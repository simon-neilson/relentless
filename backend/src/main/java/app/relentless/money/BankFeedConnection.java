package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A person's connection to a bank feed provider (FR-MON-17). The provider holds the CDR consent;
 * Relentless keeps only the provider's reference for the person, encrypted, and when the consent ends.
 */
@Entity
@Table(name = "bank_feed_connection")
class BankFeedConnection extends AbstractEntity {

    enum Status {
        /** Consent started at the provider and not yet back. */
        PENDING,
        ACTIVE,
        /** Disconnected, or the consent ended: nothing more is fetched, and what arrived stays. */
        ENDED,
        FAILED
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String provider;

    @Sealed("bank_feed_connection.provider_user_ref")
    private @Nullable String providerUserRef;

    @Sealed("bank_feed_connection.state")
    private @Nullable String state;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    private @Nullable LocalDate consentExpiresOn;

    private @Nullable Instant lastSyncedAt;

    protected BankFeedConnection() {}

    BankFeedConnection(UUID id, UUID userId, String provider, String state) {
        super(id);
        this.userId = userId;
        this.provider = provider;
        this.state = state;
        this.status = Status.PENDING;
    }

    UUID getUserId() {
        return userId;
    }

    String getProvider() {
        return provider;
    }

    @Nullable
    String getProviderUserRef() {
        return providerUserRef;
    }

    @Nullable
    String getState() {
        return state;
    }

    Status getStatus() {
        return status;
    }

    @Nullable
    LocalDate getConsentExpiresOn() {
        return consentExpiresOn;
    }

    @Nullable
    Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    void consented(String providerUserRef, @Nullable LocalDate consentExpiresOn) {
        this.providerUserRef = providerUserRef;
        this.consentExpiresOn = consentExpiresOn;
        this.state = null;
        this.status = Status.ACTIVE;
    }

    void synced(Instant at) {
        this.lastSyncedAt = at;
    }

    void end() {
        this.state = null;
        this.status = Status.ENDED;
    }

    void fail() {
        this.state = null;
        this.status = Status.FAILED;
    }
}
