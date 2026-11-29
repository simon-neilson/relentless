package app.relentless.ai.usage;

import app.relentless.ai.ModelCatalogue;
import app.relentless.common.db.RowLevelSecurity;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The usage ledger: every call to Claude with its tokens and an estimated A$ cost (SPEC §6.8). The
 * budget (FR-SET-04, M8) and the usage screen (FR-AI-05) read it.
 */
@Service
public class UsageLedger {

    private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

    private final UsageLedgerRepository entries;
    private final ModelCatalogue models;
    private final RowLevelSecurity rowLevelSecurity;
    private final Clock clock;

    public UsageLedger(
            UsageLedgerRepository entries, ModelCatalogue models, RowLevelSecurity rowLevelSecurity, Clock clock) {
        this.entries = entries;
        this.models = models;
        this.rowLevelSecurity = rowLevelSecurity;
        this.clock = clock;
    }

    /**
     * Records a call in its own transaction, so it's kept even when the turn that made it fails.
     * Returns its estimated cost.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BigDecimal record(UsageRecord record) {
        rowLevelSecurity.bindUser(record.userId());
        BigDecimal cost = costAud(record);
        entries.save(new UsageLedgerEntry(UUID.randomUUID(), record, cost, clock.instant()));
        return cost;
    }

    /** What the user has spent this calendar month, in their timezone. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public BigDecimal monthToDateAud(UUID userId, ZoneId zone) {
        Instant monthStart = clock.instant()
                .atZone(zone)
                .toLocalDate()
                .withDayOfMonth(1)
                .atStartOfDay(zone)
                .toInstant();
        return entries.costSince(userId, monthStart);
    }

    /** Use per task over [from, to). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<TaskUsage> byTask(UUID userId, Instant from, Instant to) {
        return entries.byTask(userId, from, to).stream()
                .map(row -> new TaskUsage(
                        (String) row[0],
                        ((Number) row[1]).longValue(),
                        Math.round(((Number) row[2]).doubleValue()),
                        (BigDecimal) row[3],
                        ((Number) row[4]).longValue(),
                        ((Number) row[5]).longValue()))
                .toList();
    }

    /** Every call, oldest first, for the data export. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<Map<String, Object>> export(UUID userId) {
        return entries.findByUserIdOrderByAtAsc(userId).stream()
                .map(UsageLedgerEntry::export)
                .toList();
    }

    /** The estimated A$ cost of a call, from the catalogue's prices. Unknown models cost nothing. */
    public BigDecimal costAud(UsageRecord r) {
        return models.find(r.model())
                .map(m -> {
                    ModelCatalogue.Prices p = m.prices();
                    BigDecimal usd = p.input()
                            .multiply(BigDecimal.valueOf(r.inputTokens()))
                            .add(p.output().multiply(BigDecimal.valueOf(r.outputTokens())))
                            .add(p.cacheRead().multiply(BigDecimal.valueOf(r.cacheReadTokens())))
                            .add(p.cacheWrite().multiply(BigDecimal.valueOf(r.cacheWriteTokens())))
                            .divide(MILLION, MathContext.DECIMAL64);
                    return usd.multiply(models.audPerUsd()).setScale(6, RoundingMode.HALF_UP);
                })
                .orElse(BigDecimal.ZERO.setScale(6));
    }
}
