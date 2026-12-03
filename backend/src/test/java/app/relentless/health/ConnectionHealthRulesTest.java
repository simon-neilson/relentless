package app.relentless.health;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiServiceProbe.Outcome;
import app.relentless.ai.TaskSettings;
import app.relentless.coach.usage.UsageApi;
import app.relentless.health.ConnectionHealthService.Timed;
import app.relentless.health.ConnectionHealthService.UserFacts;
import app.relentless.health.HealthApi.HealthReason;
import app.relentless.health.HealthApi.ServiceHealth;
import app.relentless.health.HealthApi.ServiceKey;
import app.relentless.health.HealthApi.ServiceState;
import app.relentless.ownai.OwnAiException;
import app.relentless.ownai.OwnAiService;
import app.relentless.sync.Aggregation;
import app.relentless.sync.DefaultState;
import app.relentless.sync.StoredAs;
import app.relentless.sync.SyncApi;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** How each check's result becomes a state and a reason (FR-SET-05). */
class ConnectionHealthRulesTest {

    private static final Instant NOW = Instant.parse("2026-11-30T09:00:00Z");
    private static final String OPUS = "claude-opus-5-5";
    private static final String HAIKU = "claude-haiku-5-5";

    @Test
    void aSlowDatabaseStillWorks() {
        assertThat(ConnectionHealthService.databaseHealth(new Timed<>(true, 40, false))
                        .state())
                .isEqualTo(ServiceState.OK);
        ServiceHealth slow = ConnectionHealthService.databaseHealth(new Timed<>(true, 900, false));
        assertThat(slow.state()).isEqualTo(ServiceState.SLOW);
        assertThat(slow.latencyMs()).isEqualTo(900);
        assertThat(ConnectionHealthService.databaseHealth(null).reason()).isEqualTo(HealthReason.UNREACHABLE);
    }

    @Test
    void anAnswerAboutAMissingModelStillProvesTheAiServiceIsUp() {
        Map<String, Timed<Outcome>> models = new LinkedHashMap<>();
        models.put(OPUS, new Timed<>(Outcome.MODEL_UNAVAILABLE, 300, false));

        ServiceHealth service =
                ConnectionHealthService.aiServiceHealth(facts(budget(UsageApi.BudgetState.OK)), cast(models));
        ServiceHealth coach = ConnectionHealthService.helperHealth(
                ServiceKey.NUTRITIONIST, facts(budget(UsageApi.BudgetState.OK)), cast(models));

        assertThat(service.state()).isEqualTo(ServiceState.OK);
        assertThat(coach.state()).isEqualTo(ServiceState.DOWN);
        assertThat(coach.reason()).isEqualTo(HealthReason.MODEL_UNAVAILABLE);
    }

    @Test
    void aRejectedKeyIsReportedOnTheAiService() {
        Map<String, Timed<Outcome>> models = new LinkedHashMap<>();
        models.put(OPUS, new Timed<>(Outcome.KEY_REJECTED, 200, false));

        ServiceHealth service =
                ConnectionHealthService.aiServiceHealth(facts(budget(UsageApi.BudgetState.OK)), cast(models));

        assertThat(service.state()).isEqualTo(ServiceState.DOWN);
        assertThat(service.reason()).isEqualTo(HealthReason.KEY_REJECTED);
    }

    @Test
    void aHelperTakesTheWorstOfItsModelsAndNamesItsMainOne() {
        Map<String, Timed<Outcome>> models = new HashMap<>();
        models.put(OPUS, new Timed<>(Outcome.OK, 250, false));
        models.put(HAIKU, new Timed<>(Outcome.BUSY, 250, false));
        UserFacts facts = facts(budget(UsageApi.BudgetState.OK));

        ServiceHealth assistant = ConnectionHealthService.helperHealth(ServiceKey.LOG_ASSISTANT, facts, cast(models));
        ServiceHealth nutritionist = ConnectionHealthService.helperHealth(ServiceKey.NUTRITIONIST, facts, cast(models));

        assertThat(assistant.state()).isEqualTo(ServiceState.ATTENTION);
        assertThat(assistant.reason()).isEqualTo(HealthReason.BUSY);
        assertThat(assistant.model()).isEqualTo(HAIKU);
        assertThat(nutritionist.state()).isEqualTo(ServiceState.OK);
        assertThat(nutritionist.latencyMs()).isEqualTo(250);
    }

    @Test
    void aPausedBudgetPausesTheHelpers() {
        UserFacts facts = facts(budget(UsageApi.BudgetState.PAUSED));
        Map<String, Timed<Outcome>> models = Map.of(OPUS, new Timed<>(Outcome.OK, 100, false));

        assertThat(ConnectionHealthService.helperHealth(ServiceKey.NUTRITIONIST, facts, cast(models))
                        .reason())
                .isEqualTo(HealthReason.BUDGET_PAUSED);
        ServiceHealth budget = ConnectionHealthService.budgetHealth(facts);
        assertThat(budget.state()).isEqualTo(ServiceState.ATTENTION);
        assertThat(budget.percentUsed()).isEqualTo(100);
        assertThat(budget.resetsOn()).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test
    void aHelperTurnedOffIsOffNotBroken() {
        UserFacts facts = new UserFacts(
                Map.of(ServiceKey.NUTRITIONIST, List.of(task("nutritionist", OPUS, false))),
                true,
                budget(UsageApi.BudgetState.OK),
                sync(null, List.of()),
                null);

        ServiceHealth health = ConnectionHealthService.helperHealth(ServiceKey.NUTRITIONIST, facts, Map.of());

        assertThat(health.state()).isEqualTo(ServiceState.OFF);
        assertThat(health.reason()).isEqualTo(HealthReason.TASK_OFF);
    }

    @Test
    void syncIsLateAfterThreeBackgroundIntervalsAndNeverUnderSixHours() {
        assertThat(syncReason(NOW.minus(Duration.ofHours(5)), SyncApi.TypeHealth.OK))
                .isNull();
        assertThat(syncReason(NOW.minus(Duration.ofHours(7)), SyncApi.TypeHealth.OK))
                .isEqualTo(HealthReason.SYNC_LATE);
        assertThat(syncReason(NOW.minus(Duration.ofHours(1)), SyncApi.TypeHealth.STALE))
                .isEqualTo(HealthReason.DATA_STALE);
        assertThat(syncReason(NOW.minus(Duration.ofHours(7)), SyncApi.TypeHealth.ERROR))
                .isEqualTo(HealthReason.SYNC_ERROR);
    }

    @Test
    void aQuietTypeTheUserIgnoredDoesNotNeedAttention() {
        UserFacts facts = new UserFacts(
                Map.of(),
                true,
                budget(UsageApi.BudgetState.OK),
                sync(NOW.minus(Duration.ofHours(1)), List.of(type(SyncApi.TypeHealth.STALE, true))),
                null);

        ServiceHealth health = ConnectionHealthService.syncHealth(facts, NOW);

        assertThat(health.state()).isEqualTo(ServiceState.OK);
        assertThat(health.reason()).isNull();
    }

    @Test
    void neverSyncedIsOff() {
        UserFacts facts = new UserFacts(Map.of(), true, budget(UsageApi.BudgetState.OK), sync(null, List.of()), null);

        ServiceHealth health = ConnectionHealthService.syncHealth(facts, NOW);

        assertThat(health.state()).isEqualTo(ServiceState.OFF);
        assertThat(health.reason()).isEqualTo(HealthReason.NEVER_SYNCED);
    }

    @Test
    void ownAiShowsItsLastCallsAndNeedsAttentionOnlyWhenTheLatestFailed() {
        assertThat(ConnectionHealthService.ownAiHealth(facts(budget(UsageApi.BudgetState.OK))))
                .isNull();

        ServiceHealth working = ConnectionHealthService.ownAiHealth(ownAi(new OwnAiService.Health(
                "Made-up AI",
                NOW.minus(Duration.ofMinutes(5)),
                OwnAiException.Reason.RATE_LIMITED,
                NOW.minus(Duration.ofHours(2)))));
        assertThat(working.key()).isEqualTo(ServiceKey.OWN_AI);
        assertThat(working.state()).isEqualTo(ServiceState.OK);
        assertThat(working.reason()).isNull();
        assertThat(working.model()).isEqualTo("Made-up AI");
        assertThat(working.lastOkAt()).isEqualTo(NOW.minus(Duration.ofMinutes(5)));
        assertThat(working.lastFailureAt()).isEqualTo(NOW.minus(Duration.ofHours(2)));

        ServiceHealth refused = ConnectionHealthService.ownAiHealth(ownAi(new OwnAiService.Health(
                "Made-up AI", NOW.minus(Duration.ofHours(2)), OwnAiException.Reason.KEY_REFUSED, NOW)));
        assertThat(refused.state()).isEqualTo(ServiceState.ATTENTION);
        assertThat(refused.reason()).isEqualTo(HealthReason.KEY_REJECTED);

        ServiceHealth neverWorked = ConnectionHealthService.ownAiHealth(
                ownAi(new OwnAiService.Health("Made-up AI", null, OwnAiException.Reason.TIMEOUT, NOW)));
        assertThat(neverWorked.reason()).isEqualTo(HealthReason.UNREACHABLE);
    }

    private static UserFacts ownAi(OwnAiService.Health health) {
        return new UserFacts(Map.of(), true, budget(UsageApi.BudgetState.OK), sync(null, List.of()), health);
    }

    private static HealthReason syncReason(Instant last, SyncApi.TypeHealth typeHealth) {
        UserFacts facts = new UserFacts(
                Map.of(), true, budget(UsageApi.BudgetState.OK), sync(last, List.of(type(typeHealth))), null);
        return ConnectionHealthService.syncHealth(facts, NOW).reason();
    }

    private static UserFacts facts(UsageApi.BudgetStatus budget) {
        return new UserFacts(
                Map.of(
                        ServiceKey.COACH, List.of(task("briefing", OPUS, true)),
                        ServiceKey.NUTRITIONIST, List.of(task("nutritionist", OPUS, true)),
                        ServiceKey.LOG_ASSISTANT, List.of(task("assistant", HAIKU, true), task("photo", OPUS, true))),
                true,
                budget,
                sync(null, List.of()),
                null);
    }

    private static TaskSettings task(String key, String model, boolean enabled) {
        return new TaskSettings(key, model, "low", null, 1000, 60, enabled, null);
    }

    private static UsageApi.BudgetStatus budget(UsageApi.BudgetState state) {
        int percent = switch (state) {
            case OK -> 10;
            case WARNING -> 85;
            case PAUSED -> 100;
        };
        return new UsageApi.BudgetStatus(
                BigDecimal.TEN,
                BigDecimal.valueOf(percent / 10),
                percent,
                state,
                LocalDate.of(2026, 11, 1),
                LocalDate.of(2026, 12, 1));
    }

    private static SyncApi.SyncStatus sync(Instant last, List<SyncApi.TypeStatus> types) {
        return new SyncApi.SyncStatus(app.relentless.sync.Hub.HEALTH_CONNECT, last, 1, types, List.of(), 60, 365, 0);
    }

    private static SyncApi.TypeStatus type(SyncApi.TypeHealth health) {
        return type(health, false);
    }

    private static SyncApi.TypeStatus type(SyncApi.TypeHealth health, boolean ignored) {
        return new SyncApi.TypeStatus(
                "steps",
                "Steps",
                StoredAs.DAILY_ACTIVITY,
                Aggregation.SUM,
                DefaultState.ENABLED,
                true,
                true,
                true,
                null,
                null,
                null,
                health,
                null,
                null,
                1,
                1,
                null,
                null,
                null,
                ignored,
                36,
                List.of());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Map<String, Timed<Outcome>> cast(Map models) {
        return models;
    }
}
