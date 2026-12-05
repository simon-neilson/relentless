package app.relentless.ai.usage;

import app.relentless.ai.ModelCatalogue;
import app.relentless.ai.PersonalAi;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.engagement.AiFunctions;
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
    private final EstimateReuseRepository reuses;
    private final ModelCatalogue models;
    private final RowLevelSecurity rowLevelSecurity;
    private final AiFunctions functions;
    private final Clock clock;
    private final RunSpendCap cap;

    public UsageLedger(
            UsageLedgerRepository entries,
            EstimateReuseRepository reuses,
            ModelCatalogue models,
            RowLevelSecurity rowLevelSecurity,
            AiFunctions functions,
            Clock clock,
            RunSpendCap cap) {
        this.entries = entries;
        this.reuses = reuses;
        this.models = models;
        this.rowLevelSecurity = rowLevelSecurity;
        this.functions = functions;
        this.clock = clock;
        this.cap = cap;
    }

    /**
     * Records a call in its own transaction, so it's kept even when the turn that made it fails.
     * Returns its estimated cost.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public BigDecimal record(UsageRecord record) {
        rowLevelSecurity.bindUser(record.userId());
        BigDecimal cost = costAud(record);
        entries.save(
                new UsageLedgerEntry(UUID.randomUUID(), record, functions.of(record.task()), cost, clock.instant()));
        cap.add(cost);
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

    /**
     * Calls on the person's own AI over [from, to) (SPEC FR-OWN-09), per provider and model, in
     * tokens. They cost Relentless nothing, and their cost to the person is the provider's to say.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<OwnAiUsage> ownAi(UUID userId, Instant from, Instant to) {
        return entries.ownAi(userId, from, to).stream()
                .map(row -> OwnAiUsage.of(
                        (String) row[0],
                        ((Number) row[1]).longValue(),
                        ((Number) row[2]).longValue(),
                        ((Number) row[3]).longValue()))
                .toList();
    }

    /**
     * One provider and model's calls on a person's own AI.
     *
     * @param provider the provider's id, such as {@code openai} or {@code self-hosted}
     * @param model the model's name; for self-hosted, never the name the person gave (SPEC FR-OWN-09)
     */
    public record OwnAiUsage(String provider, String model, long calls, long inputTokens, long outputTokens) {

        /** From the ledger's {@code own:<provider>/<model>}. */
        static OwnAiUsage of(String recorded, long calls, long input, long output) {
            String rest = recorded.substring(PersonalAi.LEDGER_PREFIX.length());
            int slash = rest.indexOf('/');
            return slash < 0
                    ? new OwnAiUsage(rest, "", calls, input, output)
                    : new OwnAiUsage(rest.substring(0, slash), rest.substring(slash + 1), calls, input, output);
        }
    }

    /**
     * Records an AI call saved by reusing an earlier estimate, for a reuse that no ledger row
     * counts (FR-AI-05): a session burn scaled from an earlier one, say.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void recordReuse(UUID userId, String task) {
        reuses.save(new EstimateReuse(UUID.randomUUID(), userId, task, clock.instant()));
    }

    /** Reuses recorded with {@link #recordReuse} over [from, to), by the task they saved. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<String, Long> reusesByTask(UUID userId, Instant from, Instant to) {
        Map<String, Long> out = new java.util.HashMap<>();
        for (Object[] row : reuses.byTask(userId, from, to)) {
            out.put((String) row[0], ((Number) row[1]).longValue());
        }
        return out;
    }

    /**
     * Use per calendar month in the user's timezone and per task, over all their calls (FR-AI-05):
     * the usage screen's history.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<MonthTaskUsage> byMonthAndTask(UUID userId, ZoneId zone) {
        return entries.byMonthAndTask(userId, zone.getId()).stream()
                .map(row -> new MonthTaskUsage(
                        row.getMonth(),
                        row.getTask(),
                        row.getCalls().longValue(),
                        row.getCostAud(),
                        row.getReused().longValue()))
                .toList();
    }

    /** Reuses recorded with {@link #recordReuse}, per calendar month in the user's timezone, then per task. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<String, Map<String, Long>> reusesByMonthAndTask(UUID userId, ZoneId zone) {
        Map<String, Map<String, Long>> out = new java.util.HashMap<>();
        for (EstimateReuseRepository.MonthTask row : reuses.byMonthAndTask(userId, zone.getId())) {
            out.computeIfAbsent(row.getMonth(), m -> new java.util.HashMap<>())
                    .put(row.getTask(), row.getReuses().longValue());
        }
        return out;
    }

    /** One task's use in one month, {@code yyyy-MM} in the user's timezone. */
    public record MonthTaskUsage(String month, String task, long calls, BigDecimal costAud, long estimatesReused) {}

    /**
     * What one of a task's calls costs on average, over all its calls; empty before its first. A
     * reused estimate is taken to save one such call.
     */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public java.util.Optional<PerCall> perCall(UUID userId, String task) {
        Object[] row = entries.perCall(userId, task).getFirst();
        if (((Number) row[0]).longValue() == 0) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(
                new PerCall(Math.round(((Number) row[1]).doubleValue()), new BigDecimal(row[2].toString())));
    }

    /** A task's mean tokens (of every kind) and mean A$ cost per call. */
    public record PerCall(long tokens, BigDecimal costAud) {}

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
