package app.relentless.money;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A budget (FR-MON-11): one goal, reading {@code money.budget.<id>}, with many category limits. It
 * goes when its goal does.
 */
@Entity
@Table(name = "money_budget")
class MoneyBudget extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID targetId;

    protected MoneyBudget() {}

    MoneyBudget(UUID id, UUID userId, UUID targetId) {
        super(id);
        this.userId = userId;
        this.targetId = targetId;
    }

    UUID getTargetId() {
        return targetId;
    }

    /** The metric its goal reads. */
    String metric() {
        return MoneyMetrics.BUDGET + key(getId());
    }

    /** A budget's id as a metric names it: its hex digits, which a target's metric allows. */
    static String key(@Nullable UUID id) {
        return id == null ? "" : id.toString().replace("-", "");
    }
}
