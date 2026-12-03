package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * A record of money in or out of an account (FR-MON-03). The amount, descriptions, note and the
 * source's id are encrypted with the person's key; the day, account, category id and statuses stay
 * readable. The amount is exact, in cents, and negative for money out.
 */
@Entity
@Table(name = "money_transaction")
class MoneyTransaction extends AbstractEntity {

    /** How it arrived. */
    enum Source {
        TYPED,
        SAID,
        FILE,
        FEED
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID accountId;

    @Column(nullable = false)
    private LocalDate occurredOn;

    @Sealed("money_transaction.amount_cents")
    private Long amountCents;

    @Sealed("money_transaction.description_raw")
    private @Nullable String descriptionRaw;

    @Sealed("money_transaction.description_clean")
    private @Nullable String descriptionClean;

    private @Nullable UUID categoryId;

    @Column(nullable = false)
    private boolean categoryConfirmed;

    @Sealed("money_transaction.note")
    private @Nullable String note;

    @Column(nullable = false)
    private boolean pending;

    private @Nullable UUID transferPairId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Source source;

    @Sealed("money_transaction.source_id")
    private @Nullable String sourceId;

    private @Nullable UUID importId;

    private @Nullable Instant deletedAt;

    protected MoneyTransaction() {}

    MoneyTransaction(UUID id, UUID userId, Source source) {
        super(id);
        this.userId = userId;
        this.source = source;
    }

    UUID getUserId() {
        return userId;
    }

    UUID getAccountId() {
        return accountId;
    }

    LocalDate getOccurredOn() {
        return occurredOn;
    }

    long getAmountCents() {
        return amountCents;
    }

    @Nullable
    String getDescriptionRaw() {
        return descriptionRaw;
    }

    @Nullable
    String getDescriptionClean() {
        return descriptionClean;
    }

    @Nullable
    UUID getCategoryId() {
        return categoryId;
    }

    boolean isCategoryConfirmed() {
        return categoryConfirmed;
    }

    @Nullable
    String getNote() {
        return note;
    }

    boolean isPending() {
        return pending;
    }

    @Nullable
    UUID getTransferPairId() {
        return transferPairId;
    }

    Source getSource() {
        return source;
    }

    @Nullable
    String getSourceId() {
        return sourceId;
    }

    @Nullable
    UUID getImportId() {
        return importId;
    }

    @Nullable
    Instant getDeletedAt() {
        return deletedAt;
    }

    void set(
            UUID accountId,
            LocalDate occurredOn,
            long amountCents,
            @Nullable String descriptionRaw,
            @Nullable String descriptionClean,
            @Nullable String note,
            boolean pending) {
        this.accountId = accountId;
        this.occurredOn = occurredOn;
        this.amountCents = amountCents;
        this.descriptionRaw = descriptionRaw;
        this.descriptionClean = descriptionClean;
        this.note = note;
        this.pending = pending;
    }

    void categorise(@Nullable UUID categoryId, boolean confirmed) {
        this.categoryId = categoryId;
        this.categoryConfirmed = categoryId != null && confirmed;
    }

    void setTransferPairId(@Nullable UUID transferPairId) {
        this.transferPairId = transferPairId;
    }

    void setSourceRef(@Nullable String sourceId, @Nullable UUID importId) {
        this.sourceId = sourceId;
        this.importId = importId;
    }

    void delete(Instant at) {
        this.deletedAt = at;
    }

    void restore() {
        this.deletedAt = null;
    }
}
