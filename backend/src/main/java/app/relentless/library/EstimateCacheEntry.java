package app.relentless.library;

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

/** An estimate the person confirmed, against the phrase they used (FR-FOOD-09). */
@Entity
@Table(name = "estimate_cache")
class EstimateCacheEntry extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01), so EstimateCache finds a phrase in code.

    @Sealed("estimate_cache.phrase_normalised")
    @Column(nullable = false)
    private String phraseNormalised;

    /** The entries logged for the phrase, as JSON. */
    @Sealed("estimate_cache.result")
    @Column(nullable = false)
    private String result;

    private String model;

    @Column(nullable = false)
    private Instant confirmedAt;

    @Sealed("estimate_cache.hits")
    @Column(nullable = false)
    private Integer hits = 0;

    private Instant lastHitAt;

    protected EstimateCacheEntry() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("phrase", phraseNormalised, 1, 500);
        ValueChecks.required("result", result);
        ValueChecks.atLeast("hits", hits, 0);
    }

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
