package app.relentless.stats.calc;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A parameter set the user has had in effect (FR-ENG-04). */
@Entity
@Table(name = "calc_profile")
class CalcProfile extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01); results name a set by its hash.

    @Sealed("calc_profile.params")
    @Column(nullable = false)
    private String params;

    @Column(nullable = false)
    private String paramsHash;

    @Sealed("calc_profile.label")
    @Column(nullable = false)
    private String label = "";

    @Column(nullable = false)
    private Instant lastUsedAt;

    protected CalcProfile() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("label", label, 0, 80);
    }

    CalcProfile(UUID id, UUID userId, String params, String paramsHash, String label, Instant lastUsedAt) {
        super(id);
        this.userId = userId;
        this.params = params;
        this.paramsHash = paramsHash;
        this.label = label;
        this.lastUsedAt = lastUsedAt;
    }

    String getParams() {
        return params;
    }

    String getParamsHash() {
        return paramsHash;
    }

    String getLabel() {
        return label;
    }

    Instant getLastUsedAt() {
        return lastUsedAt;
    }

    void used(Instant at) {
        this.lastUsedAt = at;
    }

    void setLabel(String label) {
        this.label = label;
    }
}
