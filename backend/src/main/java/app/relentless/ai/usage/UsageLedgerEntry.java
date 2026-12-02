package app.relentless.ai.usage;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One call to Claude, with its tokens and estimated cost (SPEC §6.8). Never changed once written. */
@Entity
@Table(name = "usage_ledger")
class UsageLedgerEntry extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String task;

    /** The function the call served (FR-ADM-09), or null for an agent the registry doesn't know. */
    @Column(name = "function")
    private String function;

    @Column(nullable = false)
    private String model;

    private UUID conversationId;

    @Column(nullable = false)
    private long inputTokens;

    @Column(nullable = false)
    private long outputTokens;

    @Column(nullable = false)
    private long cacheReadTokens;

    @Column(nullable = false)
    private long cacheWriteTokens;

    @Column(nullable = false)
    private BigDecimal estCostAud;

    @Column(nullable = false)
    private long latencyMs;

    @Column(nullable = false)
    private boolean escalated;

    @Column(nullable = false)
    private int estimatesReused;

    private String stopReason;

    @Column(nullable = false)
    private Instant at;

    protected UsageLedgerEntry() {}

    UsageLedgerEntry(UUID id, UsageRecord r, String function, BigDecimal costAud, Instant at) {
        super(id);
        this.userId = r.userId();
        this.task = r.task();
        this.function = function;
        this.model = r.model();
        this.conversationId = r.conversationId();
        this.inputTokens = r.inputTokens();
        this.outputTokens = r.outputTokens();
        this.cacheReadTokens = r.cacheReadTokens();
        this.cacheWriteTokens = r.cacheWriteTokens();
        this.estCostAud = costAud;
        this.latencyMs = r.latencyMs();
        this.escalated = r.escalated();
        this.estimatesReused = r.estimatesReused();
        this.stopReason = r.stopReason();
        this.at = at;
    }

    /** The row as the data export shows it. */
    java.util.Map<String, Object> export() {
        java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
        row.put("at", at);
        row.put("task", task);
        row.put("model", model);
        row.put("inputTokens", inputTokens);
        row.put("outputTokens", outputTokens);
        row.put("cacheReadTokens", cacheReadTokens);
        row.put("cacheWriteTokens", cacheWriteTokens);
        row.put("estCostAud", estCostAud);
        row.put("latencyMs", latencyMs);
        row.put("escalated", escalated);
        row.put("estimatesReused", estimatesReused);
        row.put("stopReason", stopReason);
        row.put("conversationId", conversationId);
        return row;
    }

    BigDecimal getEstCostAud() {
        return estCostAud;
    }
}
