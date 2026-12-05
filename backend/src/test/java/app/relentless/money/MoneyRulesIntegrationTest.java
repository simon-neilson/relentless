package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Categorising (FR-MON-05): starter words suggest, your rules confirm, a record you placed yourself
 * is never moved, and a batch is one change Undo takes back. Made-up payees and figures.
 */
class MoneyRulesIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";

    @Test
    void aStarterWordSuggestsAndARuleConfirmsWhatsNotPlacedByHand() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID wallet = account(user, "Wallet", "cash");
        UUID groceries = category(user, "Groceries");
        UUID fun = category(user, "Fun");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(2);

        JsonNode shop = api.body(api.post(
                MONEY + "/transactions", user.accessToken(), record(wallet, day, -4_200, "Town supermarket", null)));
        assertThat(shop.get("categoryId").stringValue()).isEqualTo(groceries.toString());
        assertThat(shop.get("categoryConfirmed").booleanValue()).isFalse();

        JsonNode loose = api.body(api.post(
                MONEY + "/transactions", user.accessToken(), record(wallet, day, -900, "Arcade on the pier", null)));
        assertThat(loose.get("categoryId").isNull()).isTrue();
        JsonNode mine = api.body(api.post(
                MONEY + "/transactions",
                user.accessToken(),
                record(wallet, day, -900, "Arcade on the pier", groceries)));

        JsonNode result = api.body(api.post(
                MONEY + "/rules",
                user.accessToken(),
                Map.of("matchText", "ARCADE", "categoryId", fun.toString(), "applyToPast", true)));
        assertThat(result.get("applied").intValue())
                .as("only the record not placed by hand")
                .isEqualTo(1);
        assertThat(category(user, day, loose)).isEqualTo(fun.toString());
        assertThat(category(user, day, mine)).isEqualTo(groceries.toString());

        // A new record now goes where the rule says, confirmed.
        JsonNode next = api.body(
                api.post(MONEY + "/transactions", user.accessToken(), record(wallet, day, -300, "arcade", null)));
        assertThat(next.get("categoryId").stringValue()).isEqualTo(fun.toString());
        assertThat(next.get("categoryConfirmed").booleanValue()).isTrue();

        assertThat(api.post(
                        "/api/v1/changesets/" + result.get("changesetId").stringValue() + "/undo",
                        user.accessToken(),
                        null))
                .hasStatusOk();
        assertThat(category(user, day, loose)).isNull();
    }

    @Test
    void rulesAreTriedInTheirOrderAndTheOrderMustNameEveryRule() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID wallet = account(user, "Wallet", "cash");
        UUID fun = category(user, "Fun");
        UUID gifts = category(user, "Gifts and giving");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        String broad = api.body(api.post(
                        MONEY + "/rules",
                        user.accessToken(),
                        Map.of("matchText", "pier", "categoryId", fun.toString())))
                .get("rule")
                .get("id")
                .stringValue();
        String narrow = api.body(api.post(
                        MONEY + "/rules",
                        user.accessToken(),
                        Map.of("matchText", "pier gift shop", "categoryId", gifts.toString())))
                .get("rule")
                .get("id")
                .stringValue();
        // The newer rule is tried first.
        JsonNode record = api.body(api.post(
                MONEY + "/transactions", user.accessToken(), record(wallet, day, -1_000, "Pier gift shop", null)));
        assertThat(record.get("categoryId").stringValue()).isEqualTo(gifts.toString());

        assertThat(api.put(MONEY + "/rules/order", user.accessToken(), Map.of("ids", List.of(broad))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        JsonNode rules =
                api.body(api.put(MONEY + "/rules/order", user.accessToken(), Map.of("ids", List.of(broad, narrow))));
        assertThat(rules.get("rules").get(0).get("id").stringValue()).isEqualTo(broad);
        record = api.body(api.post(
                MONEY + "/transactions", user.accessToken(), record(wallet, day, -1_000, "Pier gift shop", null)));
        assertThat(record.get("categoryId").stringValue()).isEqualTo(fun.toString());
    }

    @Test
    void aBatchPlacesOrDeletesManyAsOneChange() {
        TestUser user = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        turnOn(user);
        turnOn(other);
        UUID wallet = account(user, "Wallet", "cash");
        UUID fun = category(user, "Fun");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        String a = id(api.body(
                api.post(MONEY + "/transactions", user.accessToken(), record(wallet, day, -100, "one", null))));
        String b = id(api.body(
                api.post(MONEY + "/transactions", user.accessToken(), record(wallet, day, -200, "two", null))));

        assertThat(api.post(
                        MONEY + "/transactions/batch",
                        other.accessToken(),
                        Map.of(
                                "ids",
                                List.of(a),
                                "categoryId",
                                category(other, "Fun").toString())))
                .hasStatus(HttpStatus.NOT_FOUND);

        JsonNode placed = api.body(api.post(
                MONEY + "/transactions/batch",
                user.accessToken(),
                Map.of("ids", List.of(a, b), "categoryId", fun.toString())));
        assertThat(placed.get("changed").intValue()).isEqualTo(2);
        JsonNode summary = api.body(api.get(MONEY + "/summary?day=" + day, user.accessToken()));
        assertThat(summary.get("toReview").intValue()).isZero();

        JsonNode deleted = api.body(api.post(
                MONEY + "/transactions/batch", user.accessToken(), Map.of("ids", List.of(a, b), "delete", true)));
        assertThat(transactions(user, day)).isEmpty();
        api.post("/api/v1/changesets/" + deleted.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        assertThat(transactions(user, day)).hasSize(2);
    }

    @Test
    void aBatchConfirmsEachRecordsOwnCategory() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        UUID wallet = account(user, "Wallet", "cash");
        UUID groceries = category(user, "Groceries");
        LocalDate day = LocalDate.now(ZoneOffset.UTC).minusDays(1);
        // A starter word suggests Groceries, unconfirmed; the other record has no category.
        String shop = id(api.body(api.post(
                MONEY + "/transactions", user.accessToken(), record(wallet, day, -4_200, "Town supermarket", null))));
        String loose = id(api.body(
                api.post(MONEY + "/transactions", user.accessToken(), record(wallet, day, -900, "Pier arcade", null))));

        assertThat(api.post(
                        MONEY + "/transactions/batch",
                        user.accessToken(),
                        Map.of("ids", List.of(shop), "confirm", true, "delete", true)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        JsonNode confirmed = api.body(api.post(
                MONEY + "/transactions/batch",
                user.accessToken(),
                Map.of("ids", List.of(shop, loose), "confirm", true)));
        assertThat(confirmed.get("changed").intValue())
                .as("only the record with a category")
                .isEqualTo(1);
        for (JsonNode t : transactions(user, day)) {
            boolean isShop = t.get("id").stringValue().equals(shop);
            assertThat(t.get("categoryConfirmed").booleanValue()).isEqualTo(isShop);
            if (isShop) {
                assertThat(t.get("categoryId").stringValue()).isEqualTo(groceries.toString());
            }
        }

        api.post(
                "/api/v1/changesets/" + confirmed.get("changesetId").stringValue() + "/undo", user.accessToken(), null);
        for (JsonNode t : transactions(user, day)) {
            assertThat(t.get("categoryConfirmed").booleanValue()).isFalse();
        }
    }

    // --- Helpers ---

    private JsonNode transactions(TestUser user, LocalDate day) {
        return api.body(api.get(MONEY + "/transactions?from=" + day + "&to=" + day, user.accessToken()))
                .get("transactions");
    }

    private String category(TestUser user, LocalDate day, JsonNode record) {
        for (JsonNode t : transactions(user, day)) {
            if (t.get("id").stringValue().equals(id(record))) {
                return t.get("categoryId").isNull() ? null : t.get("categoryId").stringValue();
            }
        }
        throw new AssertionError("No such record");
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

    private static String id(JsonNode node) {
        return node.get("id").stringValue();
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
