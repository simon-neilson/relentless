package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** A real balance reading: from a statement, a feed, or typed in (FR-MON-08). Never a guess. */
@Entity
@Table(name = "money_balance")
class MoneyBalance extends AbstractEntity {

    enum Source {
        STATEMENT,
        FEED,
        TYPED
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID accountId;

    @Column(nullable = false)
    private LocalDate onDate;

    @Sealed("money_balance.balance_cents")
    private Long balanceCents;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source;

    protected MoneyBalance() {}

    MoneyBalance(UUID id, UUID userId, UUID accountId, LocalDate onDate, long balanceCents, Source source) {
        super(id);
        this.userId = userId;
        this.accountId = accountId;
        this.onDate = onDate;
        this.balanceCents = balanceCents;
        this.source = source;
    }

    UUID getAccountId() {
        return accountId;
    }

    LocalDate getOnDate() {
        return onDate;
    }

    long getBalanceCents() {
        return balanceCents;
    }

    Source getSource() {
        return source;
    }
}
