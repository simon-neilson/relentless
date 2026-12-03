package app.relentless.health;

import app.relentless.ai.AiServiceProbe;
import app.relentless.ai.AiSettingsService;
import app.relentless.ai.TaskSettings;
import app.relentless.coach.usage.BudgetService;
import app.relentless.coach.usage.UsageApi;
import app.relentless.common.crypto.EncryptionProbe;
import app.relentless.common.crypto.KeyUnlock;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.health.HealthApi.ConnectionHealth;
import app.relentless.health.HealthApi.HealthReason;
import app.relentless.health.HealthApi.ServiceHealth;
import app.relentless.health.HealthApi.ServiceKey;
import app.relentless.health.HealthApi.ServiceState;
import app.relentless.ownai.OwnAiException;
import app.relentless.ownai.OwnAiService;
import app.relentless.sync.SyncApi;
import app.relentless.sync.SyncStatusService;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The detailed connection health check (FR-SET-05): every service the server depends on, reached
 * for real and timed, plus where the user's AI helpers, AI budget and device sync stand.
 *
 * <p>The shared services (database, encryption, Anthropic) are checked at most every 30 seconds,
 * however often anyone asks, so the screen can't be used to hammer Cloud KMS or Anthropic. They're
 * checked in parallel, each with its own time limit, so one slow service can't hold up the rest.
 */
@Service
class ConnectionHealthService implements DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(ConnectionHealthService.class);

    /** How long one service may take before it's reported as not answering. */
    static final Duration CHECK_TIMEOUT = Duration.ofSeconds(8);

    /** Slower than these, a working service is reported as slow. */
    static final Duration DATABASE_SLOW = Duration.ofMillis(300);

    static final Duration ENCRYPTION_SLOW = Duration.ofMillis(1500);
    static final Duration AI_SERVICE_SLOW = Duration.ofMillis(2500);

    /** A sync later than this many background intervals is late; and never sooner than the floor. */
    static final int SYNC_LATE_INTERVALS = 3;

    static final Duration SYNC_LATE_FLOOR = Duration.ofHours(6);

    /** Each AI helper and the tasks it covers, its main task first (SPEC §6.2). */
    static final Map<ServiceKey, List<String>> HELPERS = helpers();

    private final JdbcTemplate jdbc;
    private final EncryptionProbe encryption;
    private final AiServiceProbe ai;
    private final AiSettingsService aiSettings;
    private final ConsentService consents;
    private final BudgetService budget;
    private final SyncStatusService sync;
    private final OwnAiService ownAi;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate readOnly;
    private final Clock clock;
    private final Cache<String, Timed<?>> recent;
    private final ExecutorService checks = Executors.newVirtualThreadPerTaskExecutor();

    ConnectionHealthService(
            JdbcTemplate jdbc,
            EncryptionProbe encryption,
            AiServiceProbe ai,
            AiSettingsService aiSettings,
            ConsentService consents,
            BudgetService budget,
            SyncStatusService sync,
            OwnAiService ownAi,
            RowLevelSecurity rowLevelSecurity,
            PlatformTransactionManager transactions,
            Clock clock) {
        this.jdbc = jdbc;
        this.encryption = encryption;
        this.ai = ai;
        this.aiSettings = aiSettings;
        this.consents = consents;
        this.budget = budget;
        this.sync = sync;
        this.ownAi = ownAi;
        this.rowLevelSecurity = rowLevelSecurity;
        this.readOnly = new TransactionTemplate(transactions);
        this.readOnly.setReadOnly(true);
        this.clock = clock;
        this.recent =
                Caffeine.newBuilder().expireAfterWrite(Duration.ofSeconds(30)).build();
    }

    ConnectionHealth check(UUID userId) {
        @Nullable UserFacts facts = userFacts(userId);

        Set<String> modelIds = new LinkedHashSet<>();
        if (facts != null) {
            facts.helpers().values().forEach(tasks -> tasks.forEach(t -> modelIds.add(t.model())));
        }

        // Started together; each waits at most CHECK_TIMEOUT.
        Future<Timed<Boolean>> database = shared("database", this::pingDatabase);
        Future<Timed<EncryptionProbe.Outcome>> keys = shared("encryption", encryption::check);
        Map<String, Future<Timed<AiServiceProbe.Outcome>>> models = new LinkedHashMap<>();
        modelIds.forEach(id -> models.put(id, shared("model:" + id, () -> ai.check(id, CHECK_TIMEOUT))));

        List<ServiceHealth> services = new ArrayList<>();
        services.add(databaseHealth(await(database)));
        services.add(encryptionHealth(await(keys)));

        Map<String, @Nullable Timed<AiServiceProbe.Outcome>> modelResults = new LinkedHashMap<>();
        models.forEach((id, future) -> modelResults.put(id, await(future)));
        services.add(aiServiceHealth(facts, modelResults));
        for (ServiceKey helper : HELPERS.keySet()) {
            ServiceHealth health = helperHealth(helper, facts, modelResults);
            // The model's name as people know it, not its id.
            services.add(
                    health.model() == null
                            ? health
                            : health.withModel(ai.label(health.model()).orElse(health.model())));
        }
        services.add(budgetHealth(facts));
        services.add(syncHealth(facts));
        @Nullable ServiceHealth own = ownAiHealth(facts);
        if (own != null) {
            services.add(own);
        }
        return new ConnectionHealth(clock.instant(), services);
    }

    // ---- What the user has set up, in one short read-only transaction -------------------------

    /**
     * @param helpers each helper's tasks as the user has them set
     * @param aiConsent whether AI processing is consented to
     * @param ownAi the person's own AI's last calls; null when none is connected
     */
    record UserFacts(
            Map<ServiceKey, List<TaskSettings>> helpers,
            boolean aiConsent,
            UsageApi.BudgetStatus budget,
            SyncApi.SyncStatus sync,
            OwnAiService.@Nullable Health ownAi) {}

    /** Null if the database can't be read. */
    private @Nullable UserFacts userFacts(UUID userId) {
        try {
            return readOnly.execute(status -> {
                rowLevelSecurity.bindUser(userId);
                Map<ServiceKey, List<TaskSettings>> helpers = new LinkedHashMap<>();
                HELPERS.forEach((helper, tasks) -> helpers.put(
                        helper,
                        tasks.stream()
                                .map(task -> aiSettings.settings(userId, task))
                                .toList()));
                return new UserFacts(
                        helpers,
                        consents.isCurrent(userId, ConsentKind.AI_PROCESSING),
                        budget.status(userId),
                        sync.status(userId),
                        ownAi.health(userId).orElse(null));
            });
        } catch (RuntimeException e) {
            log.warn(
                    "Connection health couldn't read the user's settings: {}",
                    e.getClass().getSimpleName());
            return null;
        }
    }

    // ---- The shared services --------------------------------------------------------------------

    private boolean pingDatabase() {
        Integer one = jdbc.queryForObject("select 1", Integer.class);
        return one != null && one == 1;
    }

    static ServiceHealth databaseHealth(@Nullable Timed<Boolean> result) {
        if (result == null) {
            return ServiceHealth.of(ServiceKey.DATABASE, ServiceState.DOWN, HealthReason.UNREACHABLE);
        }
        if (result.failed() || !Boolean.TRUE.equals(result.value())) {
            return ServiceHealth.of(ServiceKey.DATABASE, ServiceState.DOWN, HealthReason.FAILED)
                    .withLatency(result.ms());
        }
        return timed(ServiceKey.DATABASE, result, DATABASE_SLOW);
    }

    static ServiceHealth encryptionHealth(@Nullable Timed<EncryptionProbe.Outcome> result) {
        if (result == null) {
            return ServiceHealth.of(ServiceKey.ENCRYPTION, ServiceState.DOWN, HealthReason.UNREACHABLE);
        }
        EncryptionProbe.Outcome value = result.value();
        EncryptionProbe.Outcome outcome = result.failed() || value == null ? EncryptionProbe.Outcome.FAILED : value;
        return switch (outcome) {
            case OK -> timed(ServiceKey.ENCRYPTION, result, ENCRYPTION_SLOW);
            case NOT_CONFIGURED ->
                ServiceHealth.of(ServiceKey.ENCRYPTION, ServiceState.DOWN, HealthReason.NOT_CONFIGURED);
            case FAILED ->
                ServiceHealth.of(ServiceKey.ENCRYPTION, ServiceState.DOWN, HealthReason.FAILED)
                        .withLatency(result.ms());
        };
    }

    // ---- AI -------------------------------------------------------------------------------------

    /**
     * Anthropic itself: reachable and taking the key if any model check got an answer. A model it
     * doesn't offer still proves the service answered.
     */
    static ServiceHealth aiServiceHealth(
            @Nullable UserFacts facts, Map<String, @Nullable Timed<AiServiceProbe.Outcome>> models) {
        if (facts == null) {
            return ServiceHealth.of(ServiceKey.AI_SERVICE, ServiceState.DOWN, HealthReason.DATABASE_DOWN);
        }
        @Nullable Timed<AiServiceProbe.Outcome> answered = null;
        AiServiceProbe.Outcome worst = AiServiceProbe.Outcome.OK;
        for (@Nullable Timed<AiServiceProbe.Outcome> result : models.values()) {
            AiServiceProbe.Outcome outcome = outcome(result);
            if (outcome == AiServiceProbe.Outcome.OK || outcome == AiServiceProbe.Outcome.MODEL_UNAVAILABLE) {
                if (answered == null || (result != null && result.ms() < answered.ms())) {
                    answered = result;
                }
            } else if (worst == AiServiceProbe.Outcome.OK) {
                worst = outcome;
            }
        }
        if (answered != null && worst != AiServiceProbe.Outcome.KEY_REJECTED) {
            return timed(ServiceKey.AI_SERVICE, answered, AI_SERVICE_SLOW);
        }
        return modelProblem(ServiceKey.AI_SERVICE, worst);
    }

    /** One AI helper: on, consented, within budget, and its models available. */
    static ServiceHealth helperHealth(
            ServiceKey helper, @Nullable UserFacts facts, Map<String, @Nullable Timed<AiServiceProbe.Outcome>> models) {
        if (facts == null) {
            return ServiceHealth.of(helper, ServiceState.DOWN, HealthReason.DATABASE_DOWN);
        }
        if (!facts.aiConsent()) {
            return ServiceHealth.of(helper, ServiceState.OFF, HealthReason.CONSENT_WITHDRAWN);
        }
        List<TaskSettings> on = facts.helpers().get(helper).stream()
                .filter(TaskSettings::enabled)
                .toList();
        if (on.isEmpty()) {
            return ServiceHealth.of(helper, ServiceState.OFF, HealthReason.TASK_OFF);
        }
        String mainModel = on.getFirst().model();
        if (facts.budget().state() == UsageApi.BudgetState.PAUSED) {
            return ServiceHealth.of(helper, ServiceState.ATTENTION, HealthReason.BUDGET_PAUSED)
                    .withModel(mainModel);
        }
        // The worst of its models; the main task's time.
        AiServiceProbe.Outcome worst = AiServiceProbe.Outcome.OK;
        for (TaskSettings task : on) {
            AiServiceProbe.Outcome outcome = outcome(models.get(task.model()));
            if (severity(outcome) > severity(worst)) {
                worst = outcome;
            }
        }
        @Nullable Timed<AiServiceProbe.Outcome> main = models.get(mainModel);
        ServiceHealth health = worst == AiServiceProbe.Outcome.OK && main != null
                ? timed(helper, main, AI_SERVICE_SLOW)
                : modelProblem(helper, worst);
        return main == null
                ? health.withModel(mainModel)
                : health.withLatency(main.ms()).withModel(mainModel);
    }

    private static ServiceHealth modelProblem(ServiceKey key, AiServiceProbe.Outcome outcome) {
        return switch (outcome) {
            case OK -> ServiceHealth.of(key, ServiceState.OK, null);
            case NOT_CONFIGURED -> ServiceHealth.of(key, ServiceState.DOWN, HealthReason.NOT_CONFIGURED);
            case KEY_REJECTED -> ServiceHealth.of(key, ServiceState.DOWN, HealthReason.KEY_REJECTED);
            case MODEL_UNAVAILABLE -> ServiceHealth.of(key, ServiceState.DOWN, HealthReason.MODEL_UNAVAILABLE);
            case BUSY -> ServiceHealth.of(key, ServiceState.ATTENTION, HealthReason.BUSY);
            case UNREACHABLE -> ServiceHealth.of(key, ServiceState.DOWN, HealthReason.UNREACHABLE);
            case FAILED -> ServiceHealth.of(key, ServiceState.DOWN, HealthReason.FAILED);
        };
    }

    private static int severity(AiServiceProbe.Outcome outcome) {
        return switch (outcome) {
            case OK -> 0;
            case BUSY -> 1;
            case MODEL_UNAVAILABLE -> 2;
            case FAILED -> 3;
            case UNREACHABLE -> 4;
            case KEY_REJECTED -> 5;
            case NOT_CONFIGURED -> 6;
        };
    }

    private static AiServiceProbe.Outcome outcome(@Nullable Timed<AiServiceProbe.Outcome> result) {
        if (result == null) {
            return AiServiceProbe.Outcome.UNREACHABLE;
        }
        AiServiceProbe.Outcome value = result.value();
        return result.failed() || value == null ? AiServiceProbe.Outcome.FAILED : value;
    }

    static ServiceHealth budgetHealth(@Nullable UserFacts facts) {
        if (facts == null) {
            return ServiceHealth.of(ServiceKey.AI_BUDGET, ServiceState.DOWN, HealthReason.DATABASE_DOWN);
        }
        if (!facts.aiConsent()) {
            return ServiceHealth.of(ServiceKey.AI_BUDGET, ServiceState.OFF, HealthReason.CONSENT_WITHDRAWN);
        }
        UsageApi.BudgetStatus b = facts.budget();
        ServiceHealth health = switch (b.state()) {
            case OK -> ServiceHealth.of(ServiceKey.AI_BUDGET, ServiceState.OK, null);
            case WARNING -> ServiceHealth.of(ServiceKey.AI_BUDGET, ServiceState.ATTENTION, HealthReason.BUDGET_WARNING);
            case PAUSED -> ServiceHealth.of(ServiceKey.AI_BUDGET, ServiceState.ATTENTION, HealthReason.BUDGET_PAUSED);
        };
        return new ServiceHealth(
                health.key(),
                health.state(),
                health.reason(),
                null,
                null,
                null,
                b.percentUsed(),
                b.resetsOn(),
                null,
                null);
    }

    // ---- Device sync ----------------------------------------------------------------------------

    ServiceHealth syncHealth(@Nullable UserFacts facts) {
        return syncHealth(facts, clock.instant());
    }

    static ServiceHealth syncHealth(@Nullable UserFacts facts, Instant now) {
        if (facts == null) {
            return ServiceHealth.of(ServiceKey.DEVICE_SYNC, ServiceState.DOWN, HealthReason.DATABASE_DOWN);
        }
        SyncApi.SyncStatus s = facts.sync();
        @Nullable Instant last = s.lastSyncedAt();
        if (last == null) {
            return ServiceHealth.of(ServiceKey.DEVICE_SYNC, ServiceState.OFF, HealthReason.NEVER_SYNCED);
        }
        List<SyncApi.TypeStatus> on =
                s.types().stream().filter(SyncApi.TypeStatus::enabled).toList();
        Duration lateAfter = Duration.ofMinutes((long) s.backgroundIntervalMinutes() * SYNC_LATE_INTERVALS);
        if (lateAfter.compareTo(SYNC_LATE_FLOOR) < 0) {
            lateAfter = SYNC_LATE_FLOOR;
        }
        @Nullable HealthReason reason = null;
        if (on.stream().anyMatch(t -> t.health() == SyncApi.TypeHealth.ERROR)) {
            reason = HealthReason.SYNC_ERROR;
        } else if (last.plus(lateAfter).isBefore(now)) {
            reason = HealthReason.SYNC_LATE;
        } else if (on.stream().anyMatch(t -> t.health() == SyncApi.TypeHealth.STALE && !t.ignored())) {
            reason = HealthReason.DATA_STALE;
        }
        ServiceState state = reason == null ? ServiceState.OK : ServiceState.ATTENTION;
        return new ServiceHealth(ServiceKey.DEVICE_SYNC, state, reason, null, null, last, null, null, null, null);
    }

    // ---- Your own AI ----------------------------------------------------------------------------

    /**
     * Your own AI's row, from its last calls (FR-OWN-05). It isn't called to check: that would cost on
     * the person's own account. Null when none is connected.
     */
    static @Nullable ServiceHealth ownAiHealth(@Nullable UserFacts facts) {
        OwnAiService.@Nullable Health own = facts == null ? null : facts.ownAi();
        if (own == null) {
            return null;
        }
        @Nullable Instant ok = own.lastOkAt();
        @Nullable Instant failed = own.lastFailureAt();
        OwnAiException.@Nullable Reason why = own.lastFailure();
        @Nullable
        HealthReason reason = why != null && failed != null && (ok == null || failed.isAfter(ok)) ? reason(why) : null;
        return new ServiceHealth(
                ServiceKey.OWN_AI,
                reason == null ? ServiceState.OK : ServiceState.ATTENTION,
                reason,
                null,
                own.providerLabel(),
                null,
                null,
                null,
                ok,
                failed);
    }

    private static HealthReason reason(OwnAiException.Reason reason) {
        return switch (reason) {
            case KEY_REFUSED, NOT_ALLOWED -> HealthReason.KEY_REJECTED;
            case UNKNOWN_MODEL -> HealthReason.MODEL_UNAVAILABLE;
            case RATE_LIMITED -> HealthReason.BUSY;
            case TIMEOUT, UNAVAILABLE, BAD_ADDRESS -> HealthReason.UNREACHABLE;
            case REJECTED, BAD_ANSWER, CANT_DO -> HealthReason.FAILED;
        };
    }

    // ---- Timing, caching and time limits --------------------------------------------------------

    /**
     * A check's result and how long it took.
     *
     * @param failed it threw; {@code value} is then null
     */
    record Timed<T>(@Nullable T value, int ms, boolean failed) {}

    private static ServiceHealth timed(ServiceKey key, Timed<?> result, Duration slowAfter) {
        ServiceState state = result.ms() > slowAfter.toMillis() ? ServiceState.SLOW : ServiceState.OK;
        return ServiceHealth.of(key, state, null).withLatency(result.ms());
    }

    /** Runs a shared check, or hands back its result from the last 30 seconds. */
    @SuppressWarnings("unchecked")
    private <T> Future<Timed<T>> shared(String name, Supplier<T> check) {
        Timed<T> cached = (Timed<T>) recent.getIfPresent(name);
        if (cached != null) {
            return java.util.concurrent.CompletableFuture.completedFuture(cached);
        }
        return checks.submit(KeyUnlock.carry(() -> {
            long start = System.nanoTime();
            Timed<T> result;
            try {
                T value = check.get();
                result = new Timed<>(value, elapsedMs(start), false);
            } catch (RuntimeException e) {
                log.warn(
                        "Connection health check {} failed: {}",
                        name,
                        e.getClass().getSimpleName());
                result = new Timed<>(null, elapsedMs(start), true);
            }
            recent.put(name, result);
            return result;
        }));
    }

    /** The result, or null if it took longer than {@link #CHECK_TIMEOUT}. */
    private static <T> @Nullable Timed<T> await(Future<Timed<T>> future) {
        try {
            return future.get(CHECK_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException e) {
            future.cancel(true);
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (java.util.concurrent.ExecutionException e) {
            return null;
        }
    }

    private static int elapsedMs(long startNanos) {
        return (int) Math.min(Integer.MAX_VALUE, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
    }

    private static Map<ServiceKey, List<String>> helpers() {
        Map<ServiceKey, List<String>> helpers = new LinkedHashMap<>();
        helpers.put(ServiceKey.COACH, List.of("briefing", "ask", "weekly_review", "session_review", "session_burn"));
        helpers.put(ServiceKey.NUTRITIONIST, List.of("nutritionist"));
        helpers.put(ServiceKey.LOG_ASSISTANT, List.of("assistant", "photo"));
        return java.util.Collections.unmodifiableMap(helpers);
    }

    @Override
    public void destroy() {
        checks.shutdownNow();
    }
}
