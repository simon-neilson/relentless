package app.relentless.money;

import app.relentless.money.MoneyStarters.CategoryKind;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * Money figures, worked out by code with no AI (P2, FR-MON-03, FR-MON-08, FR-MON-09). Amounts are
 * whole cents throughout, so nothing is rounded on the way (G4). Nothing here estimates or fills in a
 * record or a balance: what isn't on record is missing, never zero.
 */
final class MoneyFigures {

    private MoneyFigures() {}

    record Txn(
            UUID accountId,
            LocalDate on,
            long cents,
            @Nullable UUID categoryId,
            boolean transfer) {}

    record Cat(UUID id, @Nullable UUID parentId, CategoryKind kind) {}

    record Acct(
            UUID id,
            boolean keptByHand,
            @Nullable LocalDate coveredTo,
            @Nullable Long openingCents,
            @Nullable LocalDate openingOn) {}

    record Reading(UUID accountId, LocalDate on, long cents) {}

    /**
     * A period's figures.
     *
     * @param spentCents spending, as a positive number: money out of spending categories, less their
     *     refunds. Records with no category count as spending when they're money out.
     * @param inCents money in: income categories, and money in with no category
     * @param byCategory each spending category's own spending, and each parent's with its children's
     * @param uncategorisedCents money out with no category
     */
    record Totals(long spentCents, long inCents, Map<UUID, Long> byCategory, long uncategorisedCents) {

        long savedCents() {
            return inCents - spentCents;
        }
    }

    /**
     * The last day every account in the figure is covered for (FR-MON-09), no later than {@code
     * today}. An account kept by hand is covered to today. Null when an account has never been
     * covered, so nothing can be judged yet.
     */
    static @Nullable LocalDate judgedTo(Collection<Acct> accounts, LocalDate today) {
        LocalDate judged = today;
        for (Acct a : accounts) {
            if (a.keptByHand()) {
                continue;
            }
            LocalDate covered = a.coveredTo();
            if (covered == null) {
                return null;
            }
            if (covered.isBefore(judged)) {
                judged = covered;
            }
        }
        return judged;
    }

    /** Spending and money in for the records from {@code from} to {@code to}, both ends counted. */
    static Totals totals(Collection<Txn> txns, Collection<Cat> cats, LocalDate from, LocalDate to) {
        Map<UUID, Cat> byId = new HashMap<>();
        for (Cat c : cats) {
            byId.put(c.id(), c);
        }
        long spent = 0;
        long in = 0;
        long uncategorised = 0;
        Map<UUID, Long> own = new LinkedHashMap<>();
        for (Txn t : txns) {
            if (t.on().isBefore(from) || t.on().isAfter(to) || t.transfer()) {
                continue;
            }
            Cat cat = t.categoryId() == null ? null : byId.get(t.categoryId());
            if (cat == null) {
                if (t.cents() < 0) {
                    spent -= t.cents();
                    uncategorised -= t.cents();
                } else {
                    in += t.cents();
                }
                continue;
            }
            switch (cat.kind()) {
                case SPENDING -> {
                    // A refund is money in to a spending category, so it takes its spending down.
                    spent -= t.cents();
                    own.merge(cat.id(), -t.cents(), Long::sum);
                }
                case INCOME -> in += t.cents();
                case TRANSFER, SAVINGS -> {
                    // Moving your own money isn't spending or income.
                }
            }
        }
        Map<UUID, Long> rolled = new LinkedHashMap<>(own);
        for (Map.Entry<UUID, Long> e : own.entrySet()) {
            Cat at = byId.get(e.getKey());
            int guard = 0;
            while (at != null && at.parentId() != null && guard++ < 16) {
                Cat parent = byId.get(at.parentId());
                if (parent == null) {
                    break;
                }
                rolled.merge(parent.id(), e.getValue(), Long::sum);
                at = parent;
            }
        }
        return new Totals(spent, in, rolled, uncategorised);
    }

    /**
     * An account's balance at the end of {@code on} (FR-MON-08): its latest real reading on or before
     * that day, carried forward by its records since; or, with no reading, its opening balance carried
     * forward. Null when it has neither: a balance is never guessed.
     */
    static @Nullable Long balance(Acct account, List<Reading> readings, Collection<Txn> txns, LocalDate on) {
        Reading latest = null;
        for (Reading r : readings) {
            if (r.accountId().equals(account.id())
                    && !r.on().isAfter(on)
                    && (latest == null || r.on().isAfter(latest.on()))) {
                latest = r;
            }
        }
        LocalDate base;
        long cents;
        Long opening = account.openingCents();
        LocalDate openingOn = account.openingOn();
        if (latest != null) {
            base = latest.on();
            cents = latest.cents();
        } else if (opening != null && openingOn != null && !openingOn.isAfter(on)) {
            base = openingOn;
            cents = opening;
        } else {
            return null;
        }
        for (Txn t : txns) {
            if (t.accountId().equals(account.id()) && t.on().isAfter(base) && !t.on().isAfter(on)) {
                cents += t.cents();
            }
        }
        return cents;
    }

    /** The median of whole cents: for an even count, the mean of the middle two, rounded down. */
    static long median(List<Long> values) {
        if (values.isEmpty()) {
            return 0;
        }
        List<Long> sorted = values.stream().sorted().toList();
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }
}
