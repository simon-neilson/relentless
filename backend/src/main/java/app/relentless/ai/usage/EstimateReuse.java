package app.relentless.ai.usage;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** An AI call saved by reusing an earlier estimate, where no ledger row counts it (FR-AI-05). */
@Entity
@Table(name = "estimate_reuse")
class EstimateReuse extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String task;

    @Column(nullable = false)
    private Instant at;

    protected EstimateReuse() {}

    EstimateReuse(UUID id, UUID userId, String task, Instant at) {
        super(id);
        this.userId = userId;
        this.task = task;
        this.at = at;
    }
}
