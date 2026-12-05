package app.relentless.logging;

import static app.relentless.logging.EntriesIntegrationTest.DAY;
import static app.relentless.logging.EntriesIntegrationTest.food;
import static app.relentless.logging.EntriesIntegrationTest.measurement;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Versions on logged entries (FR-SYNC-02, FR-SYNC-05): every change raises an entry's version, and a
 * change made from an older copy, on another device, is refused rather than written over the newer
 * one. Made-up figures.
 */
class EntryVersionsIntegrationTest extends IntegrationTest {

    @Test
    void eachChangeRaisesTheVersionAndAChangeFromAnOlderCopyIsRefused() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = logOne(user, food("Toast", 200, "08:00"));
        String id = logged.get("id").stringValue();
        long first = logged.get("version").longValue();

        JsonNode changed = only(api.body(api.patch(
                "/api/v1/entries/" + id,
                user.accessToken(),
                Map.of("food", Map.of("kcal", 240), "expectedVersion", first))));
        long second = changed.get("version").longValue();
        assertThat(second).isGreaterThan(first);

        // The other device still holds the first copy: its change is refused, and the entry keeps 240.
        var stale = api.patch(
                "/api/v1/entries/" + id,
                user.accessToken(),
                Map.of("food", Map.of("kcal", 180), "expectedVersion", first));
        assertThat(stale).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(stale).get("reason").stringValue()).isEqualTo("CHANGED_ELSEWHERE");
        JsonNode saved = only(api.body(api.get("/api/v1/entries?from=" + DAY, user.accessToken())));
        assertThat(saved.get("food").get("kcal").decimalValue()).isEqualByComparingTo("240");
        assertThat(saved.get("version").longValue()).isEqualTo(second);
    }

    @Test
    void aChangeWithoutAVersionStillGoes() {
        TestUser user = Consents.consentedUser(api);
        String id = logOne(user, food("Toast", 200, null)).get("id").stringValue();

        var change = api.patch("/api/v1/entries/" + id, user.accessToken(), Map.of("food", Map.of("kcal", 220)));

        assertThat(change).hasStatusOk();
        assertThat(api.delete("/api/v1/entries/" + id, user.accessToken(), null))
                .hasStatusOk();
    }

    @Test
    void aDeleteFromAnOlderCopyIsRefusedAndOneFromTheLatestGoes() {
        TestUser user = Consents.consentedUser(api);
        JsonNode logged = logOne(user, measurement("weight", 80.4, "kg"));
        String id = logged.get("id").stringValue();
        long first = logged.get("version").longValue();
        long second = only(api.body(api.patch(
                        "/api/v1/entries/" + id,
                        user.accessToken(),
                        Map.of("measurement", Map.of("value", 80.1), "expectedVersion", first))))
                .get("version")
                .longValue();

        assertThat(api.delete("/api/v1/entries/" + id + "?expectedVersion=" + first, user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        var deleted = api.delete("/api/v1/entries/" + id + "?expectedVersion=" + second, user.accessToken(), null);

        assertThat(deleted).hasStatusOk();
        JsonNode gone = only(api.body(deleted));
        assertThat(gone.get("deleted").booleanValue()).isTrue();
        assertThat(gone.get("version").longValue()).isGreaterThan(second);
    }

    @Test
    void undoRaisesTheVersionToo() {
        TestUser user = Consents.consentedUser(api);
        String id = logOne(user, food("Toast", 200, null)).get("id").stringValue();
        JsonNode result =
                api.body(api.patch("/api/v1/entries/" + id, user.accessToken(), Map.of("food", Map.of("kcal", 260))));
        long changed = only(result).get("version").longValue();

        assertThat(api.post(
                        "/api/v1/changesets/" + result.get("changesetId").stringValue() + "/undo",
                        user.accessToken(),
                        null))
                .hasStatusOk();

        // Undo puts the old figures back but never the old version, so a copy from before it is stale.
        JsonNode undone = only(api.body(api.get("/api/v1/entries?from=" + DAY, user.accessToken())));
        assertThat(undone.get("food").get("kcal").decimalValue()).isEqualByComparingTo("200");
        assertThat(undone.get("version").longValue()).isGreaterThan(changed);
    }

    private JsonNode logOne(TestUser user, Map<String, Object> entry) {
        var logged = api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entry)));
        assertThat(logged).hasStatus2xxSuccessful();
        return only(api.body(logged));
    }

    private static JsonNode only(JsonNode body) {
        JsonNode entries = body.get("entries");
        assertThat(entries).hasSize(1);
        return entries.get(0);
    }
}
