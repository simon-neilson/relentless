package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * One limit in a budget (FR-MON-11): a spending category's, or, with no category, everything
 * else's. The amount is encrypted with the person's key.
 */
@Entity
@Table(name = "money_budget_limit")
class MoneyBudgetLimit extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID budgetId;

    private @Nullable UUID categoryId;

    @Sealed("money_budget_limit.limit_cents")
    private Long limitCents;

    @Column(nullable = false)
    private int position;

    protected MoneyBudgetLimit() {}

    MoneyBudgetLimit(UUID id, UUID userId, UUID budgetId, @Nullable UUID categoryId, long limitCents, int position) {
        super(id);
        this.userId = userId;
        this.budgetId = budgetId;
        this.categoryId = categoryId;
        this.limitCents = limitCents;
        this.position = position;
    }

    UUID getBudgetId() {
        return budgetId;
    }

    @Nullable
    UUID getCategoryId() {
        return categoryId;
    }

    long getLimitCents() {
        return limitCents;
    }

    int getPosition() {
        return position;
    }
}
