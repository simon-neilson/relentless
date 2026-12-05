package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One account shared through a feed, and the money account it feeds (FR-MON-17). */
@Entity
@Table(name = "bank_feed_account")
class BankFeedAccount extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID connectionId;

    @Sealed("bank_feed_account.provider_account_ref")
    private String providerAccountRef;

    @Column(nullable = false)
    private UUID accountId;

    @Sealed("bank_feed_account.cursor")
    private @Nullable String cursor;

    protected BankFeedAccount() {}

    BankFeedAccount(UUID id, UUID userId, UUID connectionId, String providerAccountRef, UUID accountId) {
        super(id);
        this.userId = userId;
        this.connectionId = connectionId;
        this.providerAccountRef = providerAccountRef;
        this.accountId = accountId;
    }

    UUID getConnectionId() {
        return connectionId;
    }

    String getProviderAccountRef() {
        return providerAccountRef;
    }

    UUID getAccountId() {
        return accountId;
    }

    @Nullable
    String getCursor() {
        return cursor;
    }

    void setCursor(@Nullable String cursor) {
        this.cursor = cursor;
    }
}
