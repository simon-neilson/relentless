package app.relentless.changes;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;

/**
 * One person on two devices, a phone and the web, each keeping its own copies and its own place in
 * the change feed (SPEC §8.10, slice 6 of D80). Each scenario runs the whole contract: a change made
 * on one device is listed for the other (FR-SYNC-03), the other's change from its older copy is
 * refused rather than written over it (FR-SYNC-05), and once it catches up its change goes. Made-up
 * foods and figures.
 */
class CrossDeviceSyncIntegrationTest extends IntegrationTest {

    private static final String DAY = "2026-11-22";

    @Test
    void anEntryChangedOnTheWebIsListedForThePhoneWhoseOlderEditIsRefused() {
        TestUser user = Consents.consentedUser(api);
        Device phone = new Device(api, user);
        Device web = new Device(api, user);

        JsonNode logged = api.body(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        DAY,
                                        "description",
                                        "Banana bread",
                                        "food",
                                        Map.of("kcal", 300))))))
                .get("entries")
                .get(0);
        String id = logged.get("id").stringValue();
        long phoneCopy = logged.get("version").longValue();
        assertThat(web.catchUp()).containsExactly("food:" + id);
        long webCopy = entry(user, id).get("version").longValue();

        assertThat(api.patch(
                        "/api/v1/entries/" + id,
                        user.accessToken(),
                        Map.of("food", Map.of("kcal", 280), "expectedVersion", webCopy)))
                .hasStatusOk();

        MvcTestResult stale = api.patch(
                "/api/v1/entries/" + id,
                user.accessToken(),
                Map.of("food", Map.of("kcal", 350), "expectedVersion", phoneCopy));
        assertChangedElsewhere(stale);
        assertThat(phone.catchUp()).containsExactly("food:" + id);
        JsonNode now = entry(user, id);
        assertThat(now.get("food").get("kcal").decimalValue()).isEqualByComparingTo("280");

        assertThat(api.patch(
                        "/api/v1/entries/" + id,
                        user.accessToken(),
                        Map.of(
                                "food",
                                Map.of("kcal", 350),
                                "expectedVersion",
                                now.get("version").longValue())))
                .hasStatusOk();
        assertThat(web.catchUp()).containsExactly("food:" + id);
    }

    @Test
    void aDeleteOnOneDeviceBeatsAnEditOnTheOther() {
        TestUser user = Consents.consentedUser(api);
        Device phone = new Device(api, user);
        JsonNode logged = api.body(api.post(
                        "/api/v1/entries",
                        user.accessToken(),
                        Map.of(
                                "entries",
                                List.of(Map.of(
                                        "kind",
                                        "FOOD",
                                        "occurredOn",
                                        DAY,
                                        "description",
                                        "Fruit salad",
                                        "food",
                                        Map.of("kcal", 150))))))
                .get("entries")
                .get(0);
        String id = logged.get("id").stringValue();
        long copy = logged.get("version").longValue();
        phone.catchUp();

        // The web deletes it with its own, current copy.
        assertThat(api.delete("/api/v1/entries/" + id + "?expectedVersion=" + copy, user.accessToken(), null))
                .hasStatusOk();

        // The phone's edit from before is refused, and the feed tells it the entry went.
        assertThat(api.patch(
                        "/api/v1/entries/" + id,
                        user.accessToken(),
                        Map.of("food", Map.of("kcal", 170), "expectedVersion", copy)))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(phone.catchUp()).containsExactly("food:" + id);
        assertThat(phone.lastDeleted("food:" + id)).isTrue();
    }

    @Test
    void aLibraryFoodChangedOnThePhoneIsListedForTheWebWhoseOlderArchiveIsRefused() {
        TestUser user = Consents.consentedUser(api);
        Device web = new Device(api, user);
        Device phone = new Device(api, user);
        var created = api.post("/api/v1/library/foods", user.accessToken(), toast(200, null));
        assertThat(created).hasStatus(HttpStatus.CREATED);
        String id = api.body(created).get("id").stringValue();
        long copy = api.body(created).get("version").longValue();
        assertThat(web.catchUp()).containsExactly("foodItem:" + id);
        phone.catchUp();

        assertThat(api.put("/api/v1/library/foods/" + id, user.accessToken(), toast(240, copy)))
                .hasStatusOk();

        assertThat(api.delete("/api/v1/library/foods/" + id + "?expectedVersion=" + copy, user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(web.catchUp()).containsExactly("foodItem:" + id);
        // Logging it on the phone counts a use: the web's fresh copy stays current.
        long current = food(user, id).get("version").longValue();
        assertThat(api.post("/api/v1/library/foods/" + id + "/log", user.accessToken(), Map.of("occurredOn", DAY)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(api.delete("/api/v1/library/foods/" + id + "?expectedVersion=" + current, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    @Test
    void anOldAppThatSendsNoVersionStillChangesThings() {
        TestUser user = Consents.consentedUser(api);
        Device web = new Device(api, user);
        var created = api.post("/api/v1/library/foods", user.accessToken(), toast(200, null));
        String id = api.body(created).get("id").stringValue();

        // FR-SYNC-06: versions are optional until every app in use sends them.
        assertThat(api.put("/api/v1/library/foods/" + id, user.accessToken(), toast(220, null)))
                .hasStatusOk();
        assertThat(web.catchUp()).containsExactly("foodItem:" + id);
    }

    // --- Helpers ---

    /** A device: its place in the change feed, and what the feed last said of each record. */
    private static final class Device {
        private final TestApi api;
        private final TestUser user;
        private final Map<String, Boolean> deleted = new HashMap<>();
        private long cursor;

        Device(TestApi api, TestUser user) {
            this.api = api;
            this.user = user;
            this.cursor = ask(null).get("cursor").longValue();
        }

        /** What changed since this device last looked, as kind:id, each once. */
        List<String> catchUp() {
            JsonNode answer = ask(cursor);
            assertThat(answer.get("reset").booleanValue()).isFalse();
            cursor = answer.get("cursor").longValue();
            return answer.get("changes")
                    .valueStream()
                    .map(c -> {
                        String key =
                                c.get("kind").stringValue() + ":" + c.get("id").stringValue();
                        deleted.put(key, c.get("deleted").booleanValue());
                        return key;
                    })
                    .toList();
        }

        boolean lastDeleted(String key) {
            return deleted.get(key);
        }

        private JsonNode ask(Long since) {
            var result = api.get("/api/v1/sync/changes" + (since == null ? "" : "?since=" + since), user.accessToken());
            assertThat(result).hasStatusOk();
            return api.body(result);
        }
    }

    private void assertChangedElsewhere(MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(result).get("reason").stringValue()).isEqualTo("CHANGED_ELSEWHERE");
    }

    private JsonNode entry(TestUser user, String id) {
        return api.body(api.get("/api/v1/entries/" + id, user.accessToken()));
    }

    private JsonNode food(TestUser user, String id) {
        return api.body(api.get("/api/v1/library/foods", user.accessToken()))
                .get("foods")
                .valueStream()
                .filter(f -> f.get("id").stringValue().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private static Map<String, Object> toast(int kcal, Long expectedVersion) {
        Map<String, Object> food = new HashMap<>(Map.of("name", "Rye toast", "basis", "PER_PIECE", "kcal", kcal));
        if (expectedVersion != null) {
            food.put("expectedVersion", expectedVersion);
        }
        return food;
    }
}
