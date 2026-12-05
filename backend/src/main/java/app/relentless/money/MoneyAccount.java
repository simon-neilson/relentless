package app.relentless.money;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Somewhere money is kept or owed (FR-MON-02). Its name, the last four digits of its number and its
 * opening balance are encrypted with the person's key; its kind and dates stay readable.
 */
@Entity
@Table(name = "money_account")
class MoneyAccount extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Sealed("money_account.name")
    private String name;

    @Column(nullable = false)
    private String kind;

    @Column(nullable = false)
    private boolean countsAsSavings;

    @Column(nullable = false)
    private boolean keptByHand;

    @Sealed("money_account.last4")
    private @Nullable String last4;

    @Sealed("money_account.opening_balance_cents")
    private @Nullable Long openingBalanceCents;

    private @Nullable LocalDate openingOn;

    private @Nullable LocalDate coveredTo;

    private @Nullable Instant archivedAt;

    protected MoneyAccount() {}

    MoneyAccount(UUID id, UUID userId, String name, String kind, boolean countsAsSavings, boolean keptByHand) {
        super(id);
        this.userId = userId;
        this.name = name;
        this.kind = kind;
        this.countsAsSavings = countsAsSavings;
        this.keptByHand = keptByHand;
    }

    UUID getUserId() {
        return userId;
    }

    String getName() {
        return name;
    }

    String getKind() {
        return kind;
    }

    boolean isCountsAsSavings() {
        return countsAsSavings;
    }

    boolean isKeptByHand() {
        return keptByHand;
    }

    @Nullable
    String getLast4() {
        return last4;
    }

    @Nullable
    Long getOpeningBalanceCents() {
        return openingBalanceCents;
    }

    @Nullable
    LocalDate getOpeningOn() {
        return openingOn;
    }

    @Nullable
    LocalDate getCoveredTo() {
        return coveredTo;
    }

    @Nullable
    Instant getArchivedAt() {
        return archivedAt;
    }

    void rename(String name) {
        this.name = name;
    }

    void setKind(String kind) {
        this.kind = kind;
    }

    void setCountsAsSavings(boolean countsAsSavings) {
        this.countsAsSavings = countsAsSavings;
    }

    void setKeptByHand(boolean keptByHand) {
        this.keptByHand = keptByHand;
    }

    void setLast4(@Nullable String last4) {
        this.last4 = last4;
    }

    void setOpening(@Nullable Long cents, @Nullable LocalDate on) {
        this.openingBalanceCents = cents;
        this.openingOn = cents == null ? null : on;
    }

    /** Its records are complete to this day (FR-MON-09). It only moves forward. */
    void coveredTo(LocalDate day) {
        if (coveredTo == null || day.isAfter(coveredTo)) {
            this.coveredTo = day;
        }
    }

    /** Puts back the day it was covered to, when a load is undone (FR-HIST-02). */
    void restoreCoveredTo(@Nullable LocalDate day) {
        this.coveredTo = day;
    }

    void archive(Instant at) {
        this.archivedAt = at;
    }

    void restore() {
        this.archivedAt = null;
    }
}
