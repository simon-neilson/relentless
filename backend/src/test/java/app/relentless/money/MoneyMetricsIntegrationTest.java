package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Money as stats metrics (§5.5), so money goals are ordinary goals: only covered days count, a
 * balance is never guessed, and nothing shows until Money is on. Made-up figures.
 */
class MoneyMetricsIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";

    @Test
    void spendingCountsOnlyTheDaysEveryAccountIsCoveredFor() {
        TestUser user = Consents.consentedUser(api);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        LocalDate from = today.minusDays(6);
        String window = "range:" + from + ".." + today.minusDays(1);
        assertThat(stat(user, "money.spent", window).get("value").isNull())
                .as("off, so nothing")
                .isTrue();

        turnOn(user);
        UUID wallet = account(user, "Wallet", "cash");
        UUID eatingOut = category(user, "Eating out");
        record(user, wallet, today.minusDays(2), -1_250, eatingOut);
        record(user, wallet, today.minusDays(3), -750, eatingOut);
        record(user, wallet, today.minusDays(3), 20_000, null);

        JsonNode spent = stat(user, "money.spent", window);
        assertThat(spent.get("value").doubleValue()).isEqualTo(20.0);
        assertThat(spent.get("daysUsed").intValue()).isEqualTo(6);
        assertThat(stat(user, "money.spent.eating_out", window).get("value").doubleValue())
                .isEqualTo(20.0);
        assertThat(stat(user, "money.in", window).get("value").doubleValue()).isEqualTo(200.0);
        assertThat(stat(user, "money.saved", window).get("value").doubleValue()).isEqualTo(180.0);

        // An account never loaded holds every day back: No data, never no spend.
        account(user, "Everyday", "everyday");
        assertThat(stat(user, "money.spent", window).get("value").isNull()).isTrue();
    }

    @Test
    void aBalanceIsGivenOnlyWhereOneIsOnRecord() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        UUID savings = account(user, "Rainy day", "savings");
        api.post(
                MONEY + "/accounts/" + savings + "/balances",
                user.accessToken(),
                Map.of("onDate", today.minusDays(4).toString(), "balanceCents", 500_000));
        String window = "range:" + today.minusDays(6) + ".." + today.minusDays(1);
        // Not loaded past the reading, so no day can be given yet.
        assertThat(stat(user, "money.savings", window).get("value").isNull()).isTrue();
    }

    private JsonNode stat(TestUser user, String metric, String window) {
        return api.body(api.get(
                "/api/v1/stats?metric=" + metric + "&window=" + window + "&aggregation=sum", user.accessToken()));
    }

    private void turnOn(TestUser user) {
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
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
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", account.toString());
        body.put("occurredOn", day.toString());
        body.put("amountCents", cents);
        body.put("description", "made up");
        if (category != null) {
            body.put("categoryId", category.toString());
        }
        assertThat(api.post(MONEY + "/transactions", user.accessToken(), body)).hasStatusOk();
    }
}
