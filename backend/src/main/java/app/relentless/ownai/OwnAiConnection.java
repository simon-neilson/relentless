package app.relentless.ownai;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A person's own AI (§4.24). The key and a self-hosted address are stored encrypted with the
 * person's data key ({@code FieldCipher}); this entity only ever holds the encrypted form.
 */
@Entity
@Table(name = "own_ai_connection")
class OwnAiConnection extends AbstractEntity {

    /** What happens to a request its model can't handle (FR-OWN-04). */
    enum WhenUnable {
        /** It runs on Relentless's AI, under the person's budget. */
        RELENTLESS,
        /** It doesn't run, and the feature says why. */
        OFF
    }

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false)
    private String provider;

    /** Encrypted. */
    private String baseUrl;

    /** Encrypted. */
    private String apiKey;

    private String keyLast4;

    @Column(nullable = false)
    private String quickModel;

    @Column(nullable = false)
    private String everydayModel;

    @Column(nullable = false)
    private String strongestModel;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WhenUnable whenUnable;

    @JdbcTypeCode(SqlTypes.JSON)
    private String checks;

    private Instant checkedAt;
    private Instant lastOkAt;
    private String lastFailureCode;
    private Instant lastFailureAt;

    protected OwnAiConnection() {}

    OwnAiConnection(UUID id, UUID userId) {
        super(id);
        this.userId = userId;
    }

    UUID getUserId() {
        return userId;
    }

    String getProvider() {
        return provider;
    }

    String getBaseUrl() {
        return baseUrl;
    }

    String getApiKey() {
        return apiKey;
    }

    String getKeyLast4() {
        return keyLast4;
    }

    String getQuickModel() {
        return quickModel;
    }

    String getEverydayModel() {
        return everydayModel;
    }

    String getStrongestModel() {
        return strongestModel;
    }

    WhenUnable getWhenUnable() {
        return whenUnable;
    }

    String getChecks() {
        return checks;
    }

    Instant getCheckedAt() {
        return checkedAt;
    }

    Instant getLastOkAt() {
        return lastOkAt;
    }

    String getLastFailureCode() {
        return lastFailureCode;
    }

    Instant getLastFailureAt() {
        return lastFailureAt;
    }

    void setProvider(String provider, String encryptedBaseUrl) {
        this.provider = provider;
        this.baseUrl = encryptedBaseUrl;
    }

    void setKey(String encryptedKey, String last4) {
        this.apiKey = encryptedKey;
        this.keyLast4 = last4;
    }

    void setModels(String quick, String everyday, String strongest) {
        this.quickModel = quick;
        this.everydayModel = everyday;
        this.strongestModel = strongest;
    }

    void setWhenUnable(WhenUnable whenUnable) {
        this.whenUnable = whenUnable;
    }

    void setChecks(String checks, Instant at) {
        this.checks = checks;
        this.checkedAt = at;
    }

    void recordOk(Instant at) {
        this.lastOkAt = at;
    }

    void recordFailure(String code, Instant at) {
        this.lastFailureCode = code;
        this.lastFailureAt = at;
    }
}
