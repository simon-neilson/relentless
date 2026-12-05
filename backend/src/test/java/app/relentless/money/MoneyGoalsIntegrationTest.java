package app.relentless.money;

import static app.relentless.context.support.ContextFixtures.sectionId;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Money goals each money month (FR-MON-10, FR-MON-11): judged on the month's pace, only to the day
 * every account is covered for, and only for money figures. Made-up figures.
 */
class MoneyGoalsIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";

    @Test
    void aMonthlySpendingLimitIsJudgedOnTheMonthsPace() {
        judgedOnTheMonthsPace();
    }

    @Test
    void aMonthlySpendingLimitIsJudgedTheSameWhileTheDayIsAheadOfUtc() {
        // 4 AM where the person is: their day has begun, but UTC's date is still the day before.
        clock.pin(nextLocalTime(4, 0));
        judgedOnTheMonthsPace();
    }

    private void judgedOnTheMonthsPace() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
        LocalDate today = today();
        UUID wallet = account(user, "Wallet", "cash");
        UUID eatingOut = category(user, "Eating out");
        record(user, wallet, today, -3_000, eatingOut);

        String id = goal(user, "money.spent.eating_out", "MONTHLY");
        JsonNode g = goal(user, id, today);
        assertThat(g.get("cadence").stringValue()).isEqualTo("MONTHLY");
        assertThat(g.get("value").doubleValue()).isEqualTo(30.0);
        assertThat(g.get("status").stringValue()).isEqualTo("ON_TRACK");
        assertThat(g.get("periodFrom").stringValue())
                .isEqualTo(today.withDayOfMonth(1).toString());
        assertThat(g.get("judgedTo").isNull()).isTrue();

        record(user, wallet, today, -40_000, eatingOut);
        assertThat(goal(user, id, today).get("status").stringValue()).isEqualTo("OFF_TRACK");

        // An account never loaded holds every day back: No data, never no spending.
        account(user, "Everyday", "everyday");
        assertThat(goal(user, id, today).get("status").stringValue()).isEqualTo("NO_DATA");
    }

    @Test
    void aRecordDatedTheNewCalendarDayIsKeptAndCountsOnceThePersonsDayEnds() {
        // 1:30 AM: a bank dates a purchase by the calendar, but the person's day hasn't ended.
        Instant smallHours = nextSmallHours();
        clock.pin(smallHours);
        LocalDate calendarDate = smallHours.atZone(ZoneId.of(TestApi.TIMEZONE)).toLocalDate();
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
        LocalDate today = today();
        assertThat(today).isEqualTo(calendarDate.minusDays(1));
        UUID wallet = account(user, "Wallet", "cash");
        UUID eatingOut = category(user, "Eating out");
        record(user, wallet, today, -3_000, eatingOut);
        record(user, wallet, calendarDate, -1_000, eatingOut);

        String id = goal(user, "money.spent.eating_out", "MONTHLY");
        assertThat(goal(user, id, today).get("value").doubleValue()).isEqualTo(30.0);
        assertThat(api.post(
                        MONEY + "/transactions",
                        user.accessToken(),
                        Map.of(
                                "accountId", wallet.toString(),
                                "occurredOn", calendarDate.plusDays(1).toString(),
                                "amountCents", -500,
                                "description", "made up",
                                "categoryId", eatingOut.toString())))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void onlyMoneyGoalsRunByTheMoneyMonth() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.post(
                        "/api/v1/context/sections/" + sectionId(api, user, "goals_phases") + "/targets",
                        user.accessToken(),
                        Map.of(
                                "name", "Steps",
                                "metric", "activity.steps",
                                "comparator", "AT_LEAST",
                                "value", 200_000,
                                "unit", "steps",
                                "cadence", "MONTHLY")))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void aBudgetIsOneGoalWithALineForEachLimit() {
        TestUser user = Consents.consentedUser(api);
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
        LocalDate today = today();
        UUID wallet = account(user, "Wallet", "cash");
        UUID eatingOut = category(user, "Eating out");
        record(user, wallet, today, -3_000, eatingOut);
        record(user, wallet, today, -5_000, category(user, "Groceries"));
        String section = sectionId(api, user, "goals_phases").toString();

        Map<String, Object> rest = new java.util.HashMap<>();
        rest.put("limitCents", 30_000);
        JsonNode budget = api.body(api.post(
                MONEY + "/budgets",
                user.accessToken(),
                Map.of(
                        "sectionId",
                        section,
                        "name",
                        "Spending",
                        "limits",
                        java.util.List.of(Map.of("categoryId", eatingOut.toString(), "limitCents", 20_000), rest))));
        assertThat(budget.get("totalCents").longValue()).isEqualTo(50_000);
        String goalId = budget.get("targetId").stringValue();

        JsonNode g = goal(user, goalId, today);
        assertThat(g.get("cadence").stringValue()).isEqualTo("MONTHLY");
        assertThat(g.get("target").doubleValue()).isEqualTo(500.0);
        assertThat(g.get("value").doubleValue()).isEqualTo(80.0);
        JsonNode parts = g.get("parts");
        assertThat(parts).hasSize(2);
        assertThat(parts.get(0).get("name").stringValue()).isEqualTo("Eating out");
        assertThat(parts.get(0).get("value").doubleValue()).isEqualTo(30.0);
        assertThat(parts.get(0).get("target").doubleValue()).isEqualTo(200.0);
        assertThat(parts.get(1).get("name").stringValue()).isEqualTo("Everything else");
        assertThat(parts.get(1).get("value").doubleValue()).isEqualTo(50.0);

        // Changing the limits moves the goal's target to their sum.
        String id = budget.get("id").stringValue();
        assertThat(api.put(
                        MONEY + "/budgets/" + id + "/limits",
                        user.accessToken(),
                        Map.of(
                                "limits",
                                java.util.List.of(Map.of("categoryId", eatingOut.toString(), "limitCents", 25_000)))))
                .hasStatusOk();
        g = goal(user, goalId, today);
        assertThat(g.get("target").doubleValue()).isEqualTo(250.0);
        assertThat(g.get("value").doubleValue()).isEqualTo(30.0);
        assertThat(g.get("parts")).hasSize(1);

        // A limit on money in isn't a budget's.
        assertThat(api.put(
                        MONEY + "/budgets/" + id + "/limits",
                        user.accessToken(),
                        Map.of(
                                "limits",
                                java.util.List.of(Map.of(
                                        "categoryId", category(user, "Income").toString(), "limitCents", 100)))))
                .hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(api.delete(MONEY + "/budgets/" + id, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.get(MONEY + "/budgets/" + id, user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.body(api.get("/api/v1/goals?date=" + today, user.accessToken()))
                        .get("goals"))
                .isEmpty();
    }

    private String goal(TestUser user, String metric, String cadence) {
        var result = api.post(
                "/api/v1/context/sections/" + sectionId(api, user, "goals_phases") + "/targets",
                user.accessToken(),
                Map.of(
                        "name",
                        "Eating out",
                        "metric",
                        metric,
                        "comparator",
                        "AT_MOST",
                        "value",
                        400,
                        "unit",
                        "$",
                        "cadence",
                        cadence));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode goal(TestUser user, String id, LocalDate day) {
        for (JsonNode g : api.body(api.get("/api/v1/goals?date=" + day, user.accessToken()))
                .get("goals")) {
            if (g.get("id").stringValue().equals(id)) {
                return g;
            }
        }
        throw new AssertionError("No goal " + id);
    }

    private UUID account(TestUser user, String name, String kind) {
        JsonNode a = api.body(api.post(MONEY + "/accounts", user.accessToken(), Map.of("name", name, "kind", kind)));
        return UUID.fromString(a.get("id").stringValue());
    }

    private UUID category(TestUser user, String name) {
        for (JsonNode c :
                api.body(api.get(MONEY + "/categories", user.accessToken())).get("categories")) {
            if (c.get("name").stringValue().equals(name)) {
                return UUID.fromString(c.get("id").stringValue());
            }
        }
        throw new AssertionError("No category " + name);
    }

    private void record(TestUser user, UUID account, LocalDate day, long cents, UUID category) {
        assertThat(api.post(
                        MONEY + "/transactions",
                        user.accessToken(),
                        Map.of(
                                "accountId", account.toString(),
                                "occurredOn", day.toString(),
                                "amountCents", cents,
                                "description", "made up",
                                "categoryId", category.toString())))
                .hasStatusOk();
    }
}
