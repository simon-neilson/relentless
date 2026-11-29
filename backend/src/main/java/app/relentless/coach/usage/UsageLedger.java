package app.relentless.coach.usage;

import app.relentless.common.db.RowLevelSecurity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The usage ledger (SPEC §6.8): every call to Claude, with its tokens and estimated A$ cost.
 *
 * <p>Every AI feature records each call here, so the monthly budget (FR-SET-04) and the usage
 * screen (FR-AI-05) see all of them. It lives with the coach until M4's {@code ai} package takes it
 * over; its interface is meant to move unchanged.
 */
@Service
public class UsageLedger {

    private final UsageEntryRepository entries;
    private final ModelPrices prices;
    private final RowLevelSecurity rowLevelSecurity;

    UsageLedger(UsageEntryRepository entries, ModelPrices prices, RowLevelSecurity rowLevelSecurity) {
        this.entries = entries;
        this.prices = prices;
        this.rowLevelSecurity = rowLevelSecurity;
    }

    /** Records one call, in its own transaction, and returns its estimated cost in A$. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BigDecimal record(UUID userId, UsageRecord record) {
        rowLevelSecurity.bindUser(userId);
        BigDecimal cost = prices.costAud(record.model(), record.tokens());
        entries.save(new UsageEntry(userId, record, cost));
        return cost;
    }

    /** What the user spent in {@code [from, to)}, in A$. For a transaction already bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    BigDecimal spentAud(UUID userId, Instant from, Instant to) {
        return entries.sumCost(userId, from, to);
    }

    /** Calls in {@code [from, to)} by task, dearest first. For a transaction already bound to the user. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<UsageApi.TaskUsage> byTask(UUID userId, Instant from, Instant to) {
        Map<String, Totals> byTask = new LinkedHashMap<>();
        for (UsageEntry entry : entries.findByUserIdAndAtGreaterThanEqualAndAtLessThanOrderByAtAsc(userId, from, to)) {
            byTask.computeIfAbsent(entry.getTask(), task -> new Totals()).add(entry);
        }
        List<UsageApi.TaskUsage> result = new ArrayList<>();
        byTask.forEach((task, totals) -> result.add(totals.toApi(task)));
        result.sort((a, b) -> b.costAud().compareTo(a.costAud()));
        return result;
    }

    /** Every call the user has made, for the data export. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    List<UsageApi.ExportedUsage> export(UUID userId) {
        return entries.findByUserIdOrderByAtAsc(userId).stream()
                .map(e -> new UsageApi.ExportedUsage(
                        e.getTask(),
                        e.getModel(),
                        e.getInputTokens(),
                        e.getOutputTokens(),
                        e.getCacheReadTokens(),
                        e.getCacheWriteTokens(),
                        e.getEstCostAud(),
                        e.getLatencyMs(),
                        e.isEscalated(),
                        e.isEstimateReused(),
                        e.getOutcome(),
                        e.getAt()))
                .toList();
    }

    private static final class Totals {
        private long calls;
        private long latencyMs;
        private long escalations;
        private long reused;
        private long refusals;
        private long failures;
        private long input;
        private long output;
        private long cacheRead;
        private long cacheWrite;
        private BigDecimal cost = BigDecimal.ZERO;

        void add(UsageEntry entry) {
            calls++;
            latencyMs += entry.getLatencyMs();
            escalations += entry.isEscalated() ? 1 : 0;
            reused += entry.isEstimateReused() ? 1 : 0;
            refusals += entry.getOutcome() == UsageOutcome.REFUSED ? 1 : 0;
            failures += entry.getOutcome() == UsageOutcome.FAILED ? 1 : 0;
            input += entry.getInputTokens();
            output += entry.getOutputTokens();
            cacheRead += entry.getCacheReadTokens();
            cacheWrite += entry.getCacheWriteTokens();
            cost = cost.add(entry.getEstCostAud());
        }

        UsageApi.TaskUsage toApi(String task) {
            long totalInput = input + cacheRead + cacheWrite;
            return new UsageApi.TaskUsage(
                    task,
                    calls,
                    calls == 0 ? 0 : latencyMs / calls,
                    cost.setScale(2, RoundingMode.HALF_UP),
                    escalations,
                    ratio(escalations, calls),
                    reused,
                    refusals,
                    failures,
                    input,
                    output,
                    cacheRead,
                    cacheWrite,
                    ratio(cacheRead, totalInput));
        }

        private static double ratio(long part, long whole) {
            return whole == 0 ? 0 : Math.round(1000.0 * part / whole) / 1000.0;
        }
    }
}
