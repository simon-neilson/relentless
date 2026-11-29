package app.relentless.stats.calc;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A parameter set the user has had in effect (FR-ENG-04). */
@Entity
@Table(name = "calc_profile")
class CalcProfile extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String params;

    @Column(nullable = false)
    private String paramsHash;

    @Column(nullable = false)
    private String label;

    @Column(nullable = false)
    private Instant lastUsedAt;

    protected CalcProfile() {}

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
