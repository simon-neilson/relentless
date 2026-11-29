package app.relentless.library;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An estimate the person confirmed, against the phrase they used (FR-FOOD-09). */
@Entity
@Table(name = "estimate_cache")
class EstimateCacheEntry extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String phraseNormalised;

    /** The entries logged for the phrase, as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String result;

    private String model;

    @Column(nullable = false)
    private Instant confirmedAt;

    @Column(nullable = false)
    private int hits;

    private Instant lastHitAt;

    protected EstimateCacheEntry() {}

    EstimateCacheEntry(UUID id, UUID userId, String phrase, String result, String model, Instant confirmedAt) {
        super(id);
        this.userId = userId;
        this.phraseNormalised = phrase;
        this.result = result;
        this.model = model;
        this.confirmedAt = confirmedAt;
    }

    void confirm(String result, String model, Instant at) {
        this.result = result;
        this.model = model;
        this.confirmedAt = at;
    }

    void hit(Instant at) {
        hits++;
        lastHitAt = at;
    }

    String getPhraseNormalised() {
        return phraseNormalised;
    }

    String getResult() {
        return result;
    }

    String getModel() {
        return model;
    }

    Instant getConfirmedAt() {
        return confirmedAt;
    }

    int getHits() {
        return hits;
    }

    Instant getLastHitAt() {
        return lastHitAt;
    }
}
