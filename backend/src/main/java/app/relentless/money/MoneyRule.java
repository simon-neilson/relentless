package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A rule for categorising records (FR-MON-05): records whose cleaned description holds the text,
 * optionally within an amount range and in one account, go to the category. The text and amounts
 * are encrypted with the person's key.
 */
@Entity
@Table(name = "money_rule")
class MoneyRule extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private int position;

    @Sealed("money_rule.match_text")
    private String matchText;

    @Sealed("money_rule.min_cents")
    private @Nullable Long minCents;

    @Sealed("money_rule.max_cents")
    private @Nullable Long maxCents;

    private @Nullable UUID accountId;

    @Column(nullable = false)
    private UUID categoryId;

    protected MoneyRule() {}

    MoneyRule(UUID id, UUID userId, int position) {
        super(id);
        this.userId = userId;
        this.position = position;
    }

    int getPosition() {
        return position;
    }

    String getMatchText() {
        return matchText;
    }

    @Nullable
    Long getMinCents() {
        return minCents;
    }

    @Nullable
    Long getMaxCents() {
        return maxCents;
    }

    @Nullable
    UUID getAccountId() {
        return accountId;
    }

    UUID getCategoryId() {
        return categoryId;
    }

    void setPosition(int position) {
        this.position = position;
    }

    void set(
            String matchText,
            @Nullable Long minCents,
            @Nullable Long maxCents,
            @Nullable UUID accountId,
            UUID categoryId) {
        this.matchText = matchText;
        this.minCents = minCents;
        this.maxCents = maxCents;
        this.accountId = accountId;
        this.categoryId = categoryId;
    }
}
