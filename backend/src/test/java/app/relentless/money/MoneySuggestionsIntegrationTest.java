package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.ai.AiTestConfig;
import app.relentless.ai.RecordedClaude;
import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import tools.jackson.databind.JsonNode;

/**
 * The coach's category suggestions (FR-MON-05 step 3): one batch of cleaned descriptions, saved
 * unconfirmed, a category of the wrong kind or a name that isn't theirs ignored, and nothing asked
 * while Coach can see your money is off. Made-up records.
 */
@Import(AiTestConfig.class)
class MoneySuggestionsIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";

    @Autowired
    private RecordedClaude claude;

    @AfterEach
    void reset() {
        claude.reset();
    }

    @Test
    void suggestionsAreSavedUnconfirmedAndOnlyWhereTheyFit() {
        TestUser user = Consents.consentedUser(api);
        api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true));
        UUID wallet = wallet(user);
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        // Newest first, so these are numbers 1, 2 and 3 in the batch.
        UUID first = record(user, wallet, today, -1_650, "Zqx Holdings 4000 1234 5678 9010");
        UUID second = record(user, wallet, today.minusDays(1), 2_000, "Qwv Traders");
        UUID third = record(user, wallet, today.minusDays(2), -900, "Vbn Pty");
        claude.enqueue("money/category_suggestions");

        JsonNode answer = api.body(api.post(MONEY + "/suggestions", user.accessToken(), null));

        assertThat(answer.get("placed").intValue()).isEqualTo(1);
        String sent =
                claude.requests().getFirst().messages().getFirst().content().toString();
        assertThat(sent).contains("Zqx Holdings").doesNotContain("1234").doesNotContain("Wallet");
        Map<UUID, JsonNode> records = records(user, today);
        assertThat(records.get(first).get("categoryId").isNull()).isFalse();
        assertThat(records.get(first).get("categoryConfirmed").booleanValue()).isFalse();
        // Money in isn't groceries, and a name that isn't theirs places nothing.
        assertThat(records.get(second).get("categoryId").isNull()).isTrue();
        assertThat(records.get(third).get("categoryId").isNull()).isTrue();
    }

    @Test
    void nothingIsAskedWhileTheCoachCantSeeTheirMoney() {
        TestUser user = Consents.consentedUser(api);
        api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true, "coachCanSee", false));
        record(user, wallet(user), LocalDate.now(ZoneId.of(TestApi.TIMEZONE)), -1_000, "Zqx Holdings");

        JsonNode answer = api.body(api.post(MONEY + "/suggestions", user.accessToken(), null));

        assertThat(answer.get("placed").intValue()).isZero();
        assertThat(claude.requests()).isEmpty();
    }

    private UUID wallet(TestUser user) {
        return UUID.fromString(
                api.body(api.post(MONEY + "/accounts", user.accessToken(), Map.of("name", "Wallet", "kind", "cash")))
                        .get("id")
                        .stringValue());
    }

    private UUID record(TestUser user, UUID account, LocalDate on, long cents, String description) {
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", account);
        body.put("occurredOn", on.toString());
        body.put("amountCents", cents);
        body.put("description", description);
        return UUID.fromString(api.body(api.post(MONEY + "/transactions", user.accessToken(), body))
                .get("id")
                .stringValue());
    }

    private Map<UUID, JsonNode> records(TestUser user, LocalDate today) {
        Map<UUID, JsonNode> out = new HashMap<>();
        for (JsonNode r : api.body(api.get(
                        MONEY + "/transactions?from=" + today.minusDays(10) + "&to=" + today, user.accessToken()))
                .get("transactions")) {
            out.put(UUID.fromString(r.get("id").stringValue()), r);
        }
        return out;
    }
}
