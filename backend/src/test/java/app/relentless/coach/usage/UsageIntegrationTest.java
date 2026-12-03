package app.relentless.coach.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** The usage ledger, the monthly budget and the usage screen (FR-SET-04, FR-AI-05). */
class UsageIntegrationTest extends IntegrationTest {

    private static final String USAGE = "/api/v1/usage";
    private static final String OPUS = "claude-opus-5-5";

    @Autowired
    private UsageRecorder ledger;

    @Autowired
    private BudgetService budget;

    @Test
    void aNewUserHasSpentNothing() {
        TestUser user = api.registerUser();

        JsonNode usage = api.body(api.get(USAGE, user.accessToken()));

        assertThat(usage.get("month").stringValue()).isEqualTo(thisMonth().toString());
        assertThat(usage.get("totalCostAud").decimalValue()).isZero();
        assertThat(usage.get("tasks")).isEmpty();
        JsonNode status = usage.get("budget");
        assertThat(status.get("limitAud").decimalValue()).isEqualByComparingTo("10");
        assertThat(status.get("spentAud").decimalValue()).isZero();
        assertThat(status.get("state").stringValue()).isEqualTo("OK");
        assertThat(status.get("monthStart").stringValue())
                .isEqualTo(thisMonth().atDay(1).toString());
        assertThat(status.get("resetsOn").stringValue())
                .isEqualTo(thisMonth().plusMonths(1).atDay(1).toString());
    }

    @Test
    void theUserIsWarnedAt80PercentAndAiPausesAt100UntilTheBudgetIsRaised() {
        TestUser user = api.registerUser();
        setBudget(user, "1.00");

        // Opus 5.5 output is US$20 per million tokens, so A$0.000031 a token: 26,000 tokens is A$0.806.
        record(user, "briefing", new TokenUsage(0, 26_000, 0, 0));
        UsageApi.BudgetStatus warned = budget.status(user.id());
        assertThat(warned.state()).isEqualTo(UsageApi.BudgetState.WARNING);
        assertThat(warned.percentUsed()).isEqualTo(80);
        assertThat(budget.requireAvailable(user.id()).state()).isEqualTo(UsageApi.BudgetState.WARNING);

        record(user, "ask", new TokenUsage(0, 7_000, 0, 0));
        assertThat(budget.status(user.id()).state()).isEqualTo(UsageApi.BudgetState.PAUSED);
        assertThatThrownBy(() -> budget.requireAvailable(user.id()))
                .isInstanceOfSatisfying(BudgetService.BudgetPausedException.class, e -> {
                    assertThat(e.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
                    assertThat(e.getBody().getProperties()).containsEntry("code", "BUDGET_PAUSED");
                });

        setBudget(user, "2.00");
        assertThat(budget.requireAvailable(user.id()).state()).isEqualTo(UsageApi.BudgetState.OK);
    }

    @Test
    void theOperatorsCeilingCapsABudgetSetAboveIt() {
        TestUser user = api.registerUser();
        setBudget(user, "1000");

        // application.yml caps every user's budget at A$150 (SPEC §6.8).
        assertThat(budget.status(user.id()).limitAud()).isEqualByComparingTo("150");
    }

    @Test
    void aZeroBudgetPausesAiStraightAway() {
        TestUser user = api.registerUser();
        setBudget(user, "0");

        assertThat(budget.status(user.id()).state()).isEqualTo(UsageApi.BudgetState.PAUSED);
    }

    @Test
    void usageIsShownByTaskWithLatencyEscalationsAndReusedEstimates() {
        TestUser user = api.registerUser();
        Instant now = Instant.now();
        ledger.record(
                user.id(),
                new UsageRecord(
                        "briefing",
                        OPUS,
                        new TokenUsage(1_000, 2_000, 9_000, 0),
                        Duration.ofMillis(4_000),
                        false,
                        false,
                        UsageOutcome.OK,
                        now));
        ledger.record(
                user.id(),
                new UsageRecord(
                        "briefing",
                        OPUS,
                        new TokenUsage(1_000, 2_000, 0, 9_000),
                        Duration.ofMillis(6_000),
                        true,
                        false,
                        UsageOutcome.REFUSED,
                        now));
        ledger.record(
                user.id(),
                new UsageRecord(
                        "assistant",
                        "claude-haiku-5-5",
                        new TokenUsage(500, 100, 0, 0),
                        Duration.ofMillis(800),
                        false,
                        true,
                        UsageOutcome.OK,
                        now));

        JsonNode usage = api.body(api.get(USAGE, user.accessToken()));

        JsonNode tasks = usage.get("tasks");
        assertThat(tasks.findValuesAsString("task")).containsExactly("briefing", "assistant");
        JsonNode briefing = tasks.get(0);
        assertThat(briefing.get("calls").longValue()).isEqualTo(2);
        assertThat(briefing.get("averageLatencyMs").longValue()).isEqualTo(5_000);
        assertThat(briefing.get("escalations").longValue()).isEqualTo(1);
        assertThat(briefing.get("escalationRate").doubleValue()).isEqualTo(0.5);
        assertThat(tasks.get(1).get("estimatesReused").longValue()).isEqualTo(1);
        assertThat(usage.get("totalCostAud").decimalValue())
                .isEqualByComparingTo(briefing.get("costAud")
                        .decimalValue()
                        .add(tasks.get(1).get("costAud").decimalValue()));
    }

    @Test
    void reusedEstimatesShowAsCacheHitsWithWhatTheySaved() {
        TestUser user = api.registerUser();
        // Food: two AI estimates by the nutritionist, and one food reused on a logging call.
        record(user, "nutritionist", new TokenUsage(1_000, 1_000, 0, 0));
        record(user, "nutritionist", new TokenUsage(3_000, 1_000, 0, 0));
        ledger.record(
                user.id(),
                new UsageRecord(
                        "assistant",
                        OPUS,
                        new TokenUsage(500, 100, 0, 0),
                        Duration.ofMillis(800),
                        false,
                        true,
                        UsageOutcome.OK,
                        Instant.now()));
        // Burns: one estimated by the AI, two scaled from it.
        record(user, "session_burn", new TokenUsage(2_000, 1_000, 0, 0));
        for (int i = 0; i < 2; i++) {
            ownerJdbc()
                    .update(
                            "insert into app.estimate_reuse (id, user_id, task, at) values (gen_random_uuid(), ?, ?, now())",
                            user.id(),
                            "session_burn");
        }

        JsonNode cache = api.body(api.get(USAGE, user.accessToken())).get("cache");

        assertThat(cache.findValuesAsString("task")).containsExactly("nutritionist", "session_burn");
        JsonNode food = cache.get(0);
        assertThat(food.get("hits").longValue()).isEqualTo(1);
        assertThat(food.get("misses").longValue()).isEqualTo(2);
        assertThat(food.get("hitRate").doubleValue()).isEqualTo(0.333);
        assertThat(food.get("tokensSaved").longValue()).isEqualTo(3_000);
        JsonNode burns = cache.get(1);
        assertThat(burns.get("hits").longValue()).isEqualTo(2);
        assertThat(burns.get("misses").longValue()).isEqualTo(1);
        assertThat(burns.get("tokensSaved").longValue()).isEqualTo(6_000);
        // Each hit saves one average call: two burns reused save twice the one burn call's cost.
        java.math.BigDecimal burnCall = StreamSupport.stream(
                        api.body(api.get(USAGE, user.accessToken()))
                                .get("tasks")
                                .spliterator(),
                        false)
                .filter(t -> t.get("task").stringValue().equals("session_burn"))
                .findFirst()
                .orElseThrow()
                .get("costAud")
                .decimalValue();
        assertThat(burns.get("savedAud").decimalValue())
                .isCloseTo(burnCall.multiply(java.math.BigDecimal.TWO), within(new java.math.BigDecimal("0.01")));
    }

    @Test
    void noCacheRowsBeforeAnythingCouldBeReused() {
        TestUser user = api.registerUser();
        record(user, "briefing", new TokenUsage(1_000, 1_000, 0, 0));

        assertThat(api.body(api.get(USAGE, user.accessToken())).get("cache")).isEmpty();
    }

    @Test
    void anEarlierMonthCountsOnlyItsOwnCalls() {
        TestUser user = api.registerUser();
        record(user, "ask", new TokenUsage(1_000, 1_000, 0, 0));

        JsonNode earlier = api.body(api.get(USAGE + "?month=" + thisMonth().minusMonths(1), user.accessToken()));

        assertThat(earlier.get("tasks")).isEmpty();
        assertThat(earlier.get("totalCostAud").decimalValue()).isZero();
        assertThat(earlier.get("budget").get("spentAud").decimalValue()).isPositive();
    }

    @Test
    void theHistoryKeepsEarlierMonthsWhenTheBudgetStartsAgain() {
        TestUser user = api.registerUser();
        record(user, "ask", new TokenUsage(1_000, 1_000, 0, 0));
        record(user, "briefing", new TokenUsage(1_000, 1_000, 0, 0));
        record(user, "session_burn", new TokenUsage(2_000, 1_000, 0, 0));
        // The briefing and the burn call were last month, and a burn was reused then too.
        Instant lastMonth = thisMonth()
                .minusMonths(1)
                .atDay(15)
                .atStartOfDay(ZoneId.of("Australia/Sydney"))
                .toInstant();
        ownerJdbc()
                .update(
                        "update app.usage_ledger set at = ? where user_id = ? and task <> 'ask'",
                        java.sql.Timestamp.from(lastMonth),
                        user.id());
        ownerJdbc()
                .update(
                        "insert into app.estimate_reuse (id, user_id, task, at) values (gen_random_uuid(), ?, ?, ?)",
                        user.id(),
                        "session_burn",
                        java.sql.Timestamp.from(lastMonth));

        JsonNode usage = api.body(api.get(USAGE, user.accessToken()));

        assertThat(usage.get("tasks").findValuesAsString("task")).containsExactly("ask");
        JsonNode months = usage.get("months");
        assertThat(months.findValuesAsString("month"))
                .containsExactly(
                        thisMonth().toString(), thisMonth().minusMonths(1).toString());
        assertThat(months.get(0).get("calls").longValue()).isEqualTo(1);
        assertThat(months.get(0).get("savedAud").decimalValue()).isZero();
        JsonNode before = months.get(1);
        assertThat(before.get("calls").longValue()).isEqualTo(2);
        assertThat(before.get("costAud").decimalValue()).isPositive();
        assertThat(before.get("savedAud").decimalValue()).isPositive();

        JsonNode all = api.body(api.get(USAGE + "?allTime=true", user.accessToken()));

        assertThat(all.path("month").isNull() || all.path("month").isMissingNode())
                .isTrue();
        assertThat(all.get("tasks").findValuesAsString("task"))
                .containsExactlyInAnyOrder("ask", "briefing", "session_burn");
        assertThat(all.get("totalCostAud").decimalValue())
                .isCloseTo(
                        months.get(0)
                                .get("costAud")
                                .decimalValue()
                                .add(before.get("costAud").decimalValue()),
                        within(new java.math.BigDecimal("0.01")));
        assertThat(all.get("cache").findValuesAsString("task")).containsExactly("session_burn");
        assertThat(all.get("cache").get(0).get("hits").longValue()).isEqualTo(1);
    }

    @Test
    void aNewMonthStillListsTheCurrentMonthInTheHistory() {
        TestUser user = api.registerUser();

        JsonNode months = api.body(api.get(USAGE, user.accessToken())).get("months");

        assertThat(months.findValuesAsString("month"))
                .containsExactly(thisMonth().toString());
        assertThat(months.get(0).get("calls").longValue()).isZero();
    }

    @Test
    void callsOnTheirOwnAiAreCountedApartAndCostNothing() {
        TestUser user = api.registerUser();
        record(user, "ask", new TokenUsage(1_000, 1_000, 0, 0));
        ledger.record(
                user.id(),
                UsageRecord.ok(
                        "ask",
                        "own:made-up/made-up-large",
                        new TokenUsage(4_000, 500, 0, 0),
                        Duration.ZERO,
                        Instant.now()));
        ledger.record(
                user.id(),
                UsageRecord.ok(
                        "briefing",
                        "own:made-up/made-up-large",
                        new TokenUsage(6_000, 700, 0, 0),
                        Duration.ZERO,
                        Instant.now()));

        JsonNode usage = api.body(api.get(USAGE, user.accessToken()));

        assertThat(usage.get("tasks")).hasSize(1);
        assertThat(usage.get("tasks").get(0).get("calls").longValue()).isEqualTo(1);
        JsonNode own = usage.get("ownAi");
        assertThat(own).hasSize(1);
        assertThat(own.get(0).get("provider").stringValue()).isEqualTo("made-up");
        assertThat(own.get(0).get("model").stringValue()).isEqualTo("made-up-large");
        assertThat(own.get(0).get("calls").longValue()).isEqualTo(2);
        assertThat(own.get(0).get("inputTokens").longValue()).isEqualTo(10_000);
        assertThat(own.get(0).get("outputTokens").longValue()).isEqualTo(1_200);
    }

    @Test
    void oneUserNeverSeesAnothersUsage() {
        TestUser spender = api.registerUser();
        TestUser other = api.registerUser();
        record(spender, "ask", new TokenUsage(1_000, 1_000, 0, 0));

        assertThat(api.body(api.get(USAGE, other.accessToken())).get("tasks")).isEmpty();
    }

    private void record(TestUser user, String task, TokenUsage tokens) {
        ledger.record(user.id(), UsageRecord.ok(task, OPUS, tokens, Duration.ofSeconds(1), Instant.now()));
    }

    private void setBudget(TestUser user, String aud) {
        assertThat(api.patch(
                        "/api/v1/settings",
                        user.accessToken(),
                        Map.of(BudgetService.BUDGET_SETTING, new java.math.BigDecimal(aud))))
                .hasStatusOk();
    }

    private static YearMonth thisMonth() {
        return YearMonth.now(ZoneId.of("Australia/Sydney"));
    }
}
