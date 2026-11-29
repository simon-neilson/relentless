package app.relentless.coach.usage;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One call to Claude in the usage ledger (SPEC §6.8). It holds counts, never content. */
@Entity
@Table(name = "usage_ledger")
class UsageEntry extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String task;

    @Column(nullable = false)
    private String model;

    private long inputTokens;
    private long outputTokens;
    private long cacheReadTokens;
    private long cacheWriteTokens;

    @Column(name = "est_cost_aud", nullable = false)
    private BigDecimal estCostAud;

    private int latencyMs;
    private boolean escalated;
    private boolean estimateReused;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UsageOutcome outcome;

    @Column(nullable = false)
    private Instant at;

    protected UsageEntry() {}

    UsageEntry(UUID userId, UsageRecord record, BigDecimal estCostAud) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.task = record.task();
        this.model = record.model();
        this.inputTokens = record.tokens().inputTokens();
        this.outputTokens = record.tokens().outputTokens();
        this.cacheReadTokens = record.tokens().cacheReadTokens();
        this.cacheWriteTokens = record.tokens().cacheWriteTokens();
        this.estCostAud = estCostAud;
        this.latencyMs =
                (int) Math.min(Integer.MAX_VALUE, Math.max(0, record.latency().toMillis()));
        this.escalated = record.escalated();
        this.estimateReused = record.estimateReused();
        this.outcome = record.outcome();
        this.at = record.at();
    }

    String getTask() {
        return task;
    }

    String getModel() {
        return model;
    }

    long getInputTokens() {
        return inputTokens;
    }

    long getOutputTokens() {
        return outputTokens;
    }

    long getCacheReadTokens() {
        return cacheReadTokens;
    }

    long getCacheWriteTokens() {
        return cacheWriteTokens;
    }

    BigDecimal getEstCostAud() {
        return estCostAud;
    }

    int getLatencyMs() {
        return latencyMs;
    }

    boolean isEscalated() {
        return escalated;
    }

    boolean isEstimateReused() {
        return estimateReused;
    }

    UsageOutcome getOutcome() {
        return outcome;
    }

    Instant getAt() {
        return at;
    }
}
