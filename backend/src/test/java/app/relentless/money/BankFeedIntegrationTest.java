package app.relentless.money;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;

/**
 * Bank feeds through the API (FR-MON-17), against the made-up sandbox bank: consent comes back, the
 * shared accounts become money accounts or join one already there, records arrive once with their
 * account covered as far as the feed is complete, and disconnecting keeps or deletes what arrived.
 */
class BankFeedIntegrationTest extends IntegrationTest {

    private static final String MONEY = "/api/v1/money";
    private static final String FEEDS = MONEY + "/feeds";

    @Test
    void connectingABankBringsItsAccountsAndRecordsOnce() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        assertThat(api.body(api.get(FEEDS, user.accessToken())).get("available").booleanValue())
                .isTrue();
        // An account already loaded from files, with the same last four digits, is joined, not doubled.
        JsonNode mine = api.body(api.post(
                MONEY + "/accounts",
                user.accessToken(),
                Map.of("name", "My everyday", "kind", "everyday", "last4", "0101")));

        JsonNode feeds = connect(user);
        JsonNode feed = feeds.get("feeds").get(0);
        assertThat(feed.get("status").stringValue()).isEqualTo("ACTIVE");
        assertThat(feed.get("lastSyncedAt").isNull()).isFalse();
        assertThat(feed.get("accounts")).hasSize(2);
        assertThat(feed.get("accounts").get(0).get("accountId").stringValue())
                .isEqualTo(mine.get("id").stringValue());

        JsonNode accounts =
                api.body(api.get(MONEY + "/accounts", user.accessToken())).get("accounts");
        assertThat(accounts).hasSize(2);
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        for (JsonNode a : accounts) {
            assertThat(a.get("coveredTo").stringValue())
                    .isEqualTo(today.minusDays(2).toString());
            assertThat(a.get("balanceCents").isNull()).isFalse();
        }

        int first = records(user, today).size();
        assertThat(first).isGreaterThan(0);
        for (JsonNode r : records(user, today)) {
            assertThat(r.get("source").stringValue()).isEqualTo("FEED");
            assertThat(r.get("pending").booleanValue())
                    .isEqualTo(
                            LocalDate.parse(r.get("occurredOn").stringValue()).isAfter(today.minusDays(2)));
        }

        // Fetching again brings nothing twice, and a fetch just done isn't due again.
        api.post(FEEDS + "/sync", user.accessToken(), null);
        assertThat(api.post(FEEDS + "/sync?ifDue=true", user.accessToken(), null))
                .hasStatusOk();
        assertThat(records(user, today)).hasSize(first);
    }

    @Test
    void disconnectingKeepsOrDeletesWhatArrived() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        JsonNode feed = connect(user).get("feeds").get(0);
        LocalDate today = LocalDate.now(ZoneId.of(TestApi.TIMEZONE));
        assertThat(records(user, today)).isNotEmpty();

        JsonNode after = api.body(api.delete(
                FEEDS + "/" + feed.get("id").stringValue() + "?keepRecords=false", user.accessToken(), null));
        assertThat(after.get("feeds").get(0).get("status").stringValue()).isEqualTo("ENDED");
        assertThat(after.get("feeds").get(0).get("accounts")).isEmpty();
        assertThat(records(user, today)).isEmpty();

        // An ended feed fetches nothing more.
        api.post(FEEDS + "/sync", user.accessToken(), null);
        assertThat(records(user, today)).isEmpty();
    }

    @Test
    void aConsentThisAppDidntStartIsRefused() {
        TestUser user = Consents.consentedUser(api);
        turnOn(user);
        api.post(FEEDS + "/connect", user.accessToken(), null);
        assertThat(api.post(
                        FEEDS + "/complete",
                        user.accessToken(),
                        Map.of("state", UUID.randomUUID() + ".made-up", "code", SandboxBankFeedProvider.CODE)))
                .hasStatus(HttpStatus.BAD_REQUEST);

        TestUser other = Consents.consentedUser(api);
        turnOn(other);
        Map<String, String> back = consent(user);
        // Someone else's consent can't be finished by another account.
        assertThat(api.post(FEEDS + "/complete", other.accessToken(), back)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    private JsonNode connect(TestUser user) {
        return api.body(api.post(FEEDS + "/complete", user.accessToken(), consent(user)));
    }

    /** Starts connecting, and reads the state and code the provider sends back. */
    private Map<String, String> consent(TestUser user) {
        JsonNode started = api.body(api.post(FEEDS + "/connect", user.accessToken(), null));
        URI url = URI.create(started.get("url").stringValue());
        var query = UriComponentsBuilder.fromUri(url).build().getQueryParams();
        Map<String, String> back = new HashMap<>();
        back.put("state", URLDecoder.decode(query.getFirst("state"), StandardCharsets.UTF_8));
        back.put("code", query.getFirst("code"));
        return back;
    }

    private JsonNode records(TestUser user, LocalDate today) {
        return api.body(api.get(
                        MONEY + "/transactions?from=" + today.minusDays(120) + "&to=" + today, user.accessToken()))
                .get("transactions");
    }

    private void turnOn(TestUser user) {
        assertThat(api.put(MONEY + "/settings", user.accessToken(), Map.of("enabled", true)))
                .hasStatusOk();
    }
}
