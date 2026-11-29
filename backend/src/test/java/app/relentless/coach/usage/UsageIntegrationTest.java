package app.relentless.coach.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** The usage ledger, the monthly budget and the usage screen (FR-SET-04, FR-AI-05). */
class UsageIntegrationTest extends IntegrationTest {

    private static final String USAGE = "/api/v1/usage";
    private static final String OPUS = "claude-opus-5-5";

    @Autowired
    private UsageLedger ledger;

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
        assertThat(status.get("limitAud").decimalValue()).isEqualByComparingTo("80");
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
    void aZeroBudgetPausesAiStraightAway() {
        TestUser user = api.registerUser();
        setBudget(user, "0");

        assertThat(budget.status(user.id()).state()).isEqualTo(UsageApi.BudgetState.PAUSED);
    }

    @Test
    void usageIsShownByTaskWithLatencyEscalationsReuseAndCacheHits() {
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
        assertThat(briefing.get("refusals").longValue()).isEqualTo(1);
        assertThat(briefing.get("cacheReadTokens").longValue()).isEqualTo(9_000);
        assertThat(briefing.get("cacheHitRate").doubleValue()).isEqualTo(0.45);
        assertThat(tasks.get(1).get("estimatesReused").longValue()).isEqualTo(1);
        assertThat(usage.get("totalCostAud").decimalValue())
                .isEqualByComparingTo(briefing.get("costAud")
                        .decimalValue()
                        .add(tasks.get(1).get("costAud").decimalValue()));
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
    void oneUserNeverSeesAnothersUsage() {
        TestUser spender = api.registerUser();
        TestUser other = api.registerUser();
        record(spender, "ask", new TokenUsage(1_000, 1_000, 0, 0));

        assertThat(api.body(api.get(USAGE, other.accessToken())).get("tasks")).isEmpty();
    }

    @Test
    void usageIsInTheDataExport() {
        TestUser user = api.registerUser();
        record(user, "briefing", new TokenUsage(10, 20, 30, 40));

        JsonNode exported = api.body(api.post("/api/v1/me/export", user.accessToken(), null))
                .get("sections")
                .get("aiUsage");

        assertThat(exported).hasSize(1);
        assertThat(exported.get(0).get("task").stringValue()).isEqualTo("briefing");
        assertThat(exported.get(0).get("cacheWriteTokens").longValue()).isEqualTo(40);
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
