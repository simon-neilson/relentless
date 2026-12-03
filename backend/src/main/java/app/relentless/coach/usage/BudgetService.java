package app.relentless.coach.usage;

import app.relentless.ai.BudgetGuard;
import app.relentless.ai.PersonalAi;
import app.relentless.ai.usage.TaskUsage;
import app.relentless.ai.usage.UsageLedger;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoProperties;
import app.relentless.common.demo.DemoUsers;
import app.relentless.nutrition.Nutritionist;
import app.relentless.settings.SettingsService;
import app.relentless.training.SessionBurns;
import app.relentless.user.ProfileService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/**
 * The monthly AI budget (FR-SET-04).
 *
 * <p>The budget is the {@code ai.monthlyBudgetAud} setting, in A$, and a month is a calendar month
 * in the user's timezone. From 80% the user is warned; from 100% AI features pause until the next
 * month, or until the user raises the setting. Manual logging and charts keep working. The
 * operator's ceiling ({@link AiBudgetProperties}) caps the setting, so raising it past the ceiling
 * changes nothing.
 *
 * <p>Spend comes from M4's usage ledger, which records every call to Claude, the coach's included. As
 * the {@link BudgetGuard}, this is checked by M4's agent loop before each of its calls; the coach
 * checks it before each run.
 */
@Service
public class BudgetService implements BudgetGuard {

    static final String BUDGET_SETTING = "ai.monthlyBudgetAud";
    /** FR-SET-04: the user is warned at 80% of the budget. */
    static final int WARN_AT_PERCENT = 80;

    /** Later than any call can be, for an all-time range. */
    private static final Instant END_OF_TIME = Instant.parse("9999-01-01T00:00:00Z");

    /** The estimates that can be reused, in the order the savings card lists them. */
    private static final List<String> REUSABLE = List.of(Nutritionist.TASK, SessionBurns.TASK);

    private final UsageLedger ledger;
    private final SettingsService settings;
    private final ProfileService profiles;
    private final RowLevelSecurity rowLevelSecurity;
    private final AiBudgetProperties limits;
    private final Clock clock;
    private final org.springframework.beans.factory.ObjectProvider<PersonalAi> personal;
    private final DemoUsers demoUsers;
    private final DemoProperties demo;

    BudgetService(
            UsageLedger ledger,
            SettingsService settings,
            ProfileService profiles,
            RowLevelSecurity rowLevelSecurity,
            AiBudgetProperties limits,
            Clock clock,
            org.springframework.beans.factory.ObjectProvider<app.relentless.ai.PersonalAi> personal,
            DemoUsers demoUsers,
            DemoProperties demo) {
        this.personal = personal;
        this.demoUsers = demoUsers;
        this.demo = demo;
        this.ledger = ledger;
        this.settings = settings;
        this.profiles = profiles;
        this.rowLevelSecurity = rowLevelSecurity;
        this.limits = limits;
        this.clock = clock;
    }

    /** Where this month's budget stands. */
    @Transactional(readOnly = true)
    public UsageApi.BudgetStatus status(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return status(userId, zone(userId));
    }

    /**
     * Stops an AI feature before it calls Claude once the month's budget is used up. Someone with
     * their own AI isn't stopped here: their calls cost Relentless nothing, and whatever falls back
     * to Relentless's AI is checked on its way there ({@link #checkRelentless}, FR-OWN-09).
     *
     * @return the budget's status, for the caller to pass on (it may be a warning)
     * @throws BudgetPausedException with status 429 if AI features are paused
     */
    @Transactional(readOnly = true)
    public UsageApi.BudgetStatus requireAvailable(UUID userId) {
        UsageApi.BudgetStatus status = status(userId);
        if (status.state() == UsageApi.BudgetState.PAUSED && !ownAi(userId)) {
            throw paused(userId, status);
        }
        return status;
    }

    /** Throws {@link BudgetPausedException} (429) when AI features are paused for the month. */
    @Override
    @Transactional(readOnly = true)
    public void check(UUID userId) {
        requireAvailable(userId);
    }

    /** As {@link #check}, for a call about to run on Relentless's AI whether or not the person has their own. */
    @Override
    @Transactional(readOnly = true)
    public void checkRelentless(UUID userId) {
        UsageApi.BudgetStatus status = status(userId);
        if (status.state() == UsageApi.BudgetState.PAUSED) {
            throw paused(userId, status);
        }
    }

    private BudgetPausedException paused(UUID userId, UsageApi.BudgetStatus status) {
        return demoUsers.isDemo(userId)
                ? new BudgetPausedException(
                        status, "The demo accounts have used today's AI. AI features start again tomorrow.")
                : new BudgetPausedException(status);
    }

    private boolean ownAi(UUID userId) {
        app.relentless.ai.PersonalAi ai = personal.getIfAvailable();
        return ai != null && ai.connected(userId);
    }

    /**
     * A month of usage by task, or all of it, with this month's budget and the month-by-month
     * history (FR-AI-05). The budget resets each month; the usage it counted is kept (24 months).
     *
     * @param month the month to show, this month if null; ignored when {@code allTime}
     */
    @Transactional(readOnly = true)
    public UsageApi.UsageResponse usage(UUID userId, YearMonth month, boolean allTime) {
        rowLevelSecurity.bindUser(userId);
        ZoneId zone = zone(userId);
        YearMonth wanted = month == null ? YearMonth.now(clock.withZone(zone)) : month;
        Instant from =
                allTime ? Instant.EPOCH : wanted.atDay(1).atStartOfDay(zone).toInstant();
        Instant to = allTime
                ? END_OF_TIME
                : wanted.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
        List<TaskUsage> used = ledger.byTask(userId, from, to);
        BigDecimal total = used.stream()
                .map(TaskUsage::costAud)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
        List<UsageApi.TaskSpend> tasks = used.stream()
                .sorted(Comparator.comparing(TaskUsage::costAud).reversed())
                .map(UsageApi.TaskSpend::from)
                .toList();
        Map<String, UsageLedger.PerCall> perCall = perCall(userId);
        return new UsageApi.UsageResponse(
                allTime ? null : wanted.toString(),
                total,
                status(userId, zone),
                tasks,
                cache(userId, used, from, to, perCall),
                months(userId, zone, perCall),
                ownAi(userId, from, to));
    }

    /** Calls on the person's own AI, apart from Relentless's, in tokens (SPEC FR-OWN-09). */
    private List<UsageApi.OwnAiSpend> ownAi(UUID userId, Instant from, Instant to) {
        PersonalAi own = personal.getIfAvailable();
        return ledger.ownAi(userId, from, to).stream()
                .map(u -> new UsageApi.OwnAiSpend(
                        u.provider(),
                        own == null ? u.provider() : own.providerLabel(u.provider()),
                        u.model(),
                        u.calls(),
                        u.inputTokens(),
                        u.outputTokens()))
                .toList();
    }

    /** What one call of each reusable task costs on average, for counting what a reuse saved. */
    private Map<String, UsageLedger.PerCall> perCall(UUID userId) {
        Map<String, UsageLedger.PerCall> out = new HashMap<>();
        for (String task : REUSABLE) {
            out.put(task, ledger.perCall(userId, task).orElse(new UsageLedger.PerCall(0, BigDecimal.ZERO)));
        }
        return out;
    }

    /**
     * What reused estimates saved (FR-AI-05). Food reuses are counted on the ledger rows of the
     * calls that logged the food (FR-FOOD-09); session burns scaled from an earlier one are
     * recorded on their own (D14). A row is left out when there was neither a hit nor a miss.
     */
    private List<UsageApi.CacheSaving> cache(
            UUID userId, List<TaskUsage> used, Instant from, Instant to, Map<String, UsageLedger.PerCall> perCall) {
        Map<String, Long> calls = new HashMap<>();
        long foodReused = 0;
        for (TaskUsage u : used) {
            calls.put(u.task(), u.calls());
            foodReused += u.estimatesReused();
        }
        Map<String, Long> reused = ledger.reusesByTask(userId, from, to);
        List<UsageApi.CacheSaving> out = new ArrayList<>();
        for (String task : REUSABLE) {
            long hits = task.equals(Nutritionist.TASK) ? foodReused : reused.getOrDefault(task, 0L);
            long misses = calls.getOrDefault(task, 0L);
            if (hits + misses == 0) {
                continue;
            }
            UsageLedger.PerCall each = perCall.get(task);
            out.add(new UsageApi.CacheSaving(
                    task,
                    hits,
                    misses,
                    Math.round(1000.0 * hits / (hits + misses)) / 1000.0,
                    hits * each.tokens(),
                    each.costAud().multiply(BigDecimal.valueOf(hits)).setScale(2, RoundingMode.HALF_UP)));
        }
        return out;
    }

    /**
     * Every month with AI use, and always the current month, newest first (FR-AI-05). Savings are
     * counted as on the savings card: food reuses from the ledger rows, burn reuses on their own.
     */
    private List<UsageApi.UsageMonth> months(UUID userId, ZoneId zone, Map<String, UsageLedger.PerCall> perCall) {
        Map<String, Long> calls = new HashMap<>();
        Map<String, BigDecimal> cost = new HashMap<>();
        Map<String, BigDecimal> saved = new HashMap<>();
        BigDecimal food = perCall.get(Nutritionist.TASK).costAud();
        for (UsageLedger.MonthTaskUsage u : ledger.byMonthAndTask(userId, zone)) {
            calls.merge(u.month(), u.calls(), Long::sum);
            cost.merge(u.month(), u.costAud(), BigDecimal::add);
            saved.merge(u.month(), food.multiply(BigDecimal.valueOf(u.estimatesReused())), BigDecimal::add);
        }
        ledger.reusesByMonthAndTask(userId, zone)
                .forEach((month, byTask) -> byTask.forEach((task, hits) -> {
                    UsageLedger.PerCall each = perCall.get(task);
                    if (each != null && !task.equals(Nutritionist.TASK)) {
                        saved.merge(month, each.costAud().multiply(BigDecimal.valueOf(hits)), BigDecimal::add);
                    }
                }));
        java.util.SortedSet<String> keys = new java.util.TreeSet<>(Comparator.reverseOrder());
        keys.addAll(calls.keySet());
        keys.addAll(saved.keySet());
        keys.add(YearMonth.now(clock.withZone(zone)).toString());
        return keys.stream()
                .map(month -> new UsageApi.UsageMonth(
                        month,
                        calls.getOrDefault(month, 0L),
                        cost.getOrDefault(month, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP),
                        saved.getOrDefault(month, BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP)))
                .toList();
    }

    private UsageApi.BudgetStatus status(UUID userId, ZoneId zone) {
        if (demoUsers.isDemo(userId)) {
            return demoStatus(zone);
        }
        YearMonth month = YearMonth.now(clock.withZone(zone));
        LocalDate start = month.atDay(1);
        LocalDate next = month.plusMonths(1).atDay(1);
        BigDecimal spent = ledger.monthToDateAud(userId, zone);
        BigDecimal limit = limits.cap(settings.value(userId, BUDGET_SETTING).decimalValue());
        int percent = limit.signum() <= 0
                ? 100
                : spent.multiply(BigDecimal.valueOf(100))
                        .divide(limit, 0, RoundingMode.FLOOR)
                        .intValueExact();
        boolean exhausted = spent.compareTo(limit) >= 0;
        UsageApi.BudgetState state = exhausted
                ? UsageApi.BudgetState.PAUSED
                : percent >= WARN_AT_PERCENT ? UsageApi.BudgetState.WARNING : UsageApi.BudgetState.OK;
        return new UsageApi.BudgetStatus(
                limit.setScale(2, RoundingMode.HALF_UP),
                spent.setScale(2, RoundingMode.HALF_UP),
                percent,
                state,
                start,
                next);
    }

    /**
     * A demo account's budget is the day's, shared by every demo (FR-ACC-12): anyone can open a
     * demo, so its AI is capped by the operator, whatever the demo's own setting says.
     */
    private UsageApi.BudgetStatus demoStatus(ZoneId zone) {
        LocalDate today = LocalDate.now(clock.withZone(zone));
        BigDecimal spent = demoUsers.aiSpendSince(today.atStartOfDay(zone).toInstant());
        BigDecimal limit = demo.aiDailyCapAud();
        int percent = limit.signum() <= 0
                ? 100
                : Math.min(
                        100,
                        spent.multiply(BigDecimal.valueOf(100))
                                .divide(limit, 0, RoundingMode.FLOOR)
                                .intValue());
        UsageApi.BudgetState state = spent.compareTo(limit) >= 0
                ? UsageApi.BudgetState.PAUSED
                : percent >= WARN_AT_PERCENT ? UsageApi.BudgetState.WARNING : UsageApi.BudgetState.OK;
        return new UsageApi.BudgetStatus(
                limit.setScale(2, RoundingMode.HALF_UP),
                spent.setScale(2, RoundingMode.HALF_UP),
                percent,
                state,
                today,
                today.plusDays(1));
    }

    private ZoneId zone(UUID userId) {
        return ZoneId.of(profiles.get(userId).timezone());
    }

    /** AI features are paused for the rest of the month (FR-SET-04): 429, with when they resume. */
    public static class BudgetPausedException extends ErrorResponseException {

        public static final String CODE = "BUDGET_PAUSED";

        public BudgetPausedException(UsageApi.BudgetStatus status) {
            this(
                    status,
                    "This month's AI budget is used up. AI features start again on " + status.resetsOn()
                            + ", or raise the budget in Settings.");
        }

        BudgetPausedException(UsageApi.BudgetStatus status, String detail) {
            super(
                    HttpStatus.TOO_MANY_REQUESTS,
                    ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS, detail),
                    null);
            getBody().setProperty("code", CODE);
            getBody().setProperty("resetsOn", status.resetsOn().toString());
        }
    }
}
