package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Money through the API (SPEC §4.25): off until the person turns it on, records with Undo, numbers
 * masked, and the month's figures judged only as far as every account is covered. Made-up figures.
 */
class MoneyIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";

    @Test
    void moneyIsOffUntilThePersonTurnsItOn() {
        TestUser user = Consents.consentedUser(api);
        JsonNode settings = api.body(api.get(MONEY + "/settings", user.accessToken()));
        assertThat(settings.get("enabled").booleanValue()).isFalse();
        assertThat(settings.get("accountKinds")).isNotEmpty();
        assertThat(api.get(MONEY + "/accounts", user.accessToken())).hasStatus(HttpStatus.CONFLICT);

        turnOn(user);
        JsonNode categories =
                api.body(api.get(MONEY + "/categories", user.accessToken())).get("categories");
        assertThat(categories).hasSizeGreaterThan(3);

        // Turning it off and on again adds no second copy of the starters.
        api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", false));
        turnOn(user);
        assertThat(api.body(api.get(MONEY + "/categories", user.accessToken())).get("categories"))
                .hasSize(categories.size());
    }

    @Test
    void aTypedRecordIsMaskedCountedAndUndone() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID cash = account(user, "Wallet", "cash");
        UUID spending = category(user, "SPENDING");
        LocalDate today = LocalDate.now(ZoneOffset.UTC).minusDays(1);

        JsonNode record = api.body(api.post(
                MONEY + "/transactions",
                user.accessToken(),
                record(cash, today, -1_450, "Paid with 4000 1234 5678 9010 at a stall", spending)));
        assertThat(record.get("description").stringValue()).isEqualTo("Paid with ··9010 at a stall");
        assertThat(record.get("categoryConfirmed").booleanValue()).isTrue();

        JsonNode summary = api.body(api.get(MONEY + "/summary?day=" + today, user.accessToken()));
        assertThat(summary.get("spentCents").longValue()).isEqualTo(1_450);
        // Cash is kept by hand, so its records are complete and the month is judged to the end of the data.
        assertThat(summary.get("judgedTo").isNull()).isFalse();

        String changeset = record.get("changesetId").stringValue();
        assertThat(api.post("/api/v1/changesets/" + changeset + "/undo", user.accessToken(), null))
                .hasStatusOk();
        summary = api.body(api.get(MONEY + "/summary?day=" + today, user.accessToken()));
        assertThat(summary.get("spentCents").longValue()).isZero();
    }

    @Test
    void anAccountNeverLoadedHoldsTheMonthBackAndIsNamed() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        account(user, "Everyday", "everyday");
        JsonNode summary = api.body(api.get(MONEY + "/summary", user.accessToken()));
        assertThat(summary.get("judgedTo").isNull()).isTrue();
        assertThat(summary.get("missing").get(0).stringValue()).isEqualTo("Everyday");
    }

    @Test
    void aBalanceIsCarriedFromAReadingAndNeverGuessed() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID savings = account(user, "Rainy day", "savings");
        JsonNode accounts =
                api.body(api.get(MONEY + "/accounts", user.accessToken())).get("accounts");
        assertThat(accounts.get(0).get("balanceCents").isNull()).isTrue();
        assertThat(accounts.get(0).get("countsAsSavings").booleanValue()).isTrue();

        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(10);
        JsonNode account = api.body(api.post(
                MONEY + "/accounts/" + savings + "/balances",
                user.accessToken(),
                Map.of("onDate", day.toString(), "balanceCents", 123_400)));
        assertThat(account.get("balanceCents").longValue()).isEqualTo(123_400);

        api.post(
                MONEY + "/transactions",
                user.accessToken(),
                record(savings, day.plusDays(2), 10_000, "Moved in", null));
        accounts = api.body(api.get(MONEY + "/accounts", user.accessToken())).get("accounts");
        assertThat(accounts.get(0).get("balanceCents").longValue()).isEqualTo(133_400);
    }

    @Test
    void recordsCantBeInTheFutureOrInSomeoneElsesAccount() {
        TestUser user = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        turnOn(user);
        turnOn(other);
        UUID mine = account(user, "Wallet", "cash");
        UUID theirs = account(other, "Wallet", "cash");
        LocalDate tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(2);
        assertThat(api.post(MONEY + "/transactions", user.accessToken(), record(mine, tomorrow, -100, "x", null)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(
                        MONEY + "/transactions",
                        user.accessToken(),
                        record(theirs, tomorrow.minusDays(3), -100, "x", null)))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void eachCategoryIsComparedWithItsUsualMonth() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID cash = account(user, "Wallet", "cash");
        UUID spending = category(user, "SPENDING");
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        LocalDate lastMonth = today.withDayOfMonth(1).minusDays(1);
        api.post(MONEY + "/transactions", user.accessToken(), record(cash, lastMonth, -10_000, "made up", spending));
        api.post(
                MONEY + "/transactions",
                user.accessToken(),
                record(cash, lastMonth.minusMonths(1), -30_000, "made up", spending));
        api.post(MONEY + "/transactions", user.accessToken(), record(cash, today, -5_000, "made up", spending));

        JsonNode figure = api.body(api.get(MONEY + "/summary?day=" + today, user.accessToken()))
                .get("byCategory")
                .get(0);
        assertThat(figure.get("categoryId").stringValue()).isEqualTo(spending.toString());
        assertThat(figure.get("spentCents").longValue()).isEqualTo(5_000);
        // The median of the two months before: $100 and $300.
        assertThat(figure.get("usualCents").longValue()).isEqualTo(20_000);
    }

    @Test
    void turningMoneyOnAddsItsSessionCategoryOnce() {
        TestUser user = Consents.consentedUser(api);
        assertThat(moneyCategory(user)).isNull();

        turnOn(user);
        JsonNode money = moneyCategory(user);
        assertThat(money).isNotNull();
        assertThat(money.get("panel").stringValue()).isEqualTo("money");
        assertThat(money.get("burnsEnergy").booleanValue()).isFalse();
        JsonNode checkIn = money.get("types").get(0);
        assertThat(checkIn.get("key").stringValue()).isEqualTo("money_checkin");
        assertThat(checkIn.get("totals")).hasSize(2);

        // Off and on again adds no second copy, and adds what it had before.
        api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", false));
        turnOn(user);
        int moneyCategories = 0;
        for (JsonNode c : api.body(api.get("/api/v1/session-categories", user.accessToken()))
                .get("categories")) {
            if ("money".equals(c.path("panel").stringValue(null))) {
                moneyCategories++;
            }
        }
        assertThat(moneyCategories).isEqualTo(1);
    }

    @Test
    void aCheckInRecordsWhatItReviewedWithTheSession() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        JsonNode checkIn = moneyCategory(user).get("types").get(0);
        String metric = null;
        for (JsonNode m : checkIn.get("metrics")) {
            if (m.get("metric").stringValue().endsWith(".records_reviewed")) {
                metric = m.get("metric").stringValue();
            }
        }
        assertThat(metric).isNotNull();
        String id = UUID.randomUUID().toString();
        assertThat(api.post(
                        "/api/v1/workouts",
                        user.accessToken(),
                        Map.of(
                                "id",
                                id,
                                "name",
                                "Check-in",
                                "sessionTypeId",
                                checkIn.get("id").stringValue())))
                .hasStatus(HttpStatus.CREATED);

        // Only the type's own recorded totals, and the session stays open when one isn't.
        assertThat(api.post(
                        "/api/v1/workouts/" + id + "/finish",
                        user.accessToken(),
                        Map.of("totals", Map.of("made_up", 1))))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(api.post(
                        "/api/v1/workouts/" + id + "/finish",
                        user.accessToken(),
                        Map.of("totals", Map.of("records_reviewed", 6, "records_categorised", 4))))
                .hasStatusOk();

        // The session's day, as the app counts it: until 3 AM it's still yesterday.
        LocalDate today = today();
        String window = "&window=range:" + today + ".." + today + "&aggregation=sum";
        JsonNode value = api.body(api.get("/api/v1/stats?metric=" + metric + window, user.accessToken()))
                .get("value");
        assertThat(value.doubleValue()).isEqualTo(6);
    }

    /** The person's Money session category, or null when they have none. */
    private JsonNode moneyCategory(TestUser user) {
        for (JsonNode c : api.body(api.get("/api/v1/session-categories", user.accessToken()))
                .get("categories")) {
            if ("money".equals(c.path("panel").stringValue(null))) {
                return c;
            }
        }
        return null;
    }

    private void turnOn(TestUser user) {
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
    }

    private UUID account(TestUser user, String name, String kind) {
        JsonNode a = api.body(api.post(MONEY + "/accounts", user.accessToken(), Map.of("name", name, "kind", kind)));
        return UUID.fromString(a.get("id").stringValue());
    }

    private UUID category(TestUser user, String kind) {
        for (JsonNode c :
                api.body(api.get(MONEY + "/categories", user.accessToken())).get("categories")) {
            if (c.get("kind").stringValue().equals(kind)) {
                return UUID.fromString(c.get("id").stringValue());
            }
        }
        throw new AssertionError("No " + kind + " category");
    }

    private static Map<String, Object> record(
            UUID account, LocalDate day, long cents, String description, UUID category) {
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", account.toString());
        body.put("occurredOn", day.toString());
        body.put("amountCents", cents);
        body.put("description", description);
        if (category != null) {
            body.put("categoryId", category.toString());
        }
        return body;
    }
}
