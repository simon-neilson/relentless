package app.relentless.changes;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** What changed since an app last looked (SPEC §8.10, FR-SYNC-02 to FR-SYNC-04). */
class ChangesIntegrationTest extends IntegrationTest {

    private static final String DAY = "2026-11-21";

    @Test
    void withNoCursorTheAnswerIsWhereToStartFrom() {
        TestUser user = Consents.consentedUser(api);
        log(user, food("Coffee", 60));

        JsonNode start = changes(user, null);

        assertThat(start.get("changes")).isEmpty();
        assertThat(start.get("cursor").longValue()).isPositive();
        assertThat(start.get("more").booleanValue()).isFalse();
        assertThat(start.get("reset").booleanValue()).isFalse();
    }

    @Test
    void eachChangedRecordIsListedOnceAsItIsNowWithAVersionThatGoesUp() {
        TestUser user = Consents.consentedUser(api);
        long cursor = cursor(user);
        String rice = id(log(user, food("Rice", 200)));

        JsonNode logged = changes(user, cursor);
        assertThat(kinds(logged)).containsExactly("food:" + rice);
        long first = logged.get("changes").get(0).get("version").longValue();
        assertThat(first).isGreaterThan(cursor);
        assertThat(logged.get("cursor").longValue()).isEqualTo(first);

        api.patch("/api/v1/entries/" + rice, user.accessToken(), Map.of("food", Map.of("kcal", 340)));
        api.delete("/api/v1/entries/" + rice, user.accessToken(), null);

        JsonNode later = changes(user, cursor);
        assertThat(later.get("changes")).hasSize(1);
        JsonNode change = later.get("changes").get(0);
        assertThat(change.get("version").longValue()).isGreaterThan(first);
        // Soft-deleted, as the Log deletes, with Undo.
        assertThat(change.get("deleted").booleanValue()).isTrue();
        assertThat(changes(user, later.get("cursor").longValue()).get("changes"))
                .isEmpty();
    }

    @Test
    void aDiscardedSessionIsListedAsDeleted() {
        TestUser user = Consents.consentedUser(api);
        String id = UUID.randomUUID().toString();
        assertThat(api.post("/api/v1/workouts", user.accessToken(), Map.of("id", id, "name", "Strength")))
                .hasStatus(HttpStatus.CREATED);
        long cursor = cursor(user);

        assertThat(api.delete("/api/v1/workouts/" + id, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);

        JsonNode gone = changes(user, cursor);
        assertThat(kinds(gone)).containsExactly("session:" + id);
        assertThat(gone.get("changes").get(0).get("deleted").booleanValue()).isTrue();
    }

    @Test
    void anotherPersonsChangesArentListed() {
        TestUser user = Consents.consentedUser(api);
        TestUser other = Consents.consentedUser(api);
        long cursor = cursor(user);

        log(other, food("Toast", 200));

        assertThat(changes(user, cursor).get("changes")).isEmpty();
    }

    @Test
    void oneChangeIsNeverSplitAcrossPages() {
        TestUser user = Consents.consentedUser(api);
        long cursor = cursor(user);
        log(user, food("Toast", 200), food("Juice", 110));
        log(user, food("Apple", 80));

        // The first change touched two entries: both come, though the page holds one.
        JsonNode first = api.body(api.get("/api/v1/sync/changes?since=" + cursor + "&limit=1", user.accessToken()));
        assertThat(first.get("changes")).hasSize(2);
        assertThat(first.get("more").booleanValue()).isTrue();

        JsonNode second = api.body(api.get(
                "/api/v1/sync/changes?since=" + first.get("cursor").longValue() + "&limit=1", user.accessToken()));
        assertThat(second.get("changes")).hasSize(1);
        assertThat(second.get("more").booleanValue()).isFalse();
    }

    @Test
    void anAppThatLookedBeforeTheSweepIsToldToReload() throws Exception {
        TestUser user = Consents.consentedUser(api);
        long before = cursor(user);
        log(user, food("Toast", 200));
        long after = cursor(user);
        ownerJdbc()
                .update(
                        "update app.sync_change set changed_at = now() - interval '91 days' where user_id = ?",
                        user.id());

        for (String statement : sweep()) {
            ownerJdbc().update(statement);
        }

        assertThat(changes(user, before).get("reset").booleanValue()).isTrue();
        JsonNode current = changes(user, after);
        assertThat(current.get("reset").booleanValue()).isFalse();
        assertThat(current.get("changes")).isEmpty();
        // A cursor from the future, as after a restore, reloads too.
        assertThat(changes(user, after + 1000).get("reset").booleanValue()).isTrue();
    }

    @Test
    void aChangedSettingIsNoted() {
        TestUser user = Consents.consentedUser(api);
        long cursor = cursor(user);

        api.patch("/api/v1/settings", user.accessToken(), Map.of("bmr.startKcal", 2200));

        assertThat(changes(user, cursor)
                        .get("changes")
                        .valueStream()
                        .map(c -> c.get("kind").stringValue()))
                .containsOnly("setting");
    }

    // --- Helpers ---

    private JsonNode changes(TestUser user, Long since) {
        var result = api.get("/api/v1/sync/changes" + (since == null ? "" : "?since=" + since), user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private long cursor(TestUser user) {
        return changes(user, null).get("cursor").longValue();
    }

    private static List<String> kinds(JsonNode answer) {
        return answer.get("changes")
                .valueStream()
                .map(c -> c.get("kind").stringValue() + ":" + c.get("id").stringValue())
                .toList();
    }

    private static List<String> sweep() throws Exception {
        String sql = new ClassPathResource("db/retention/100_sync_change.sql")
                .getContentAsString(StandardCharsets.UTF_8)
                .replaceAll("(?m)^--.*$", "");
        return java.util.Arrays.stream(sql.split(";"))
                .map(String::strip)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static Map<String, Object> food(String description, int kcal) {
        return Map.of("kind", "FOOD", "occurredOn", DAY, "description", description, "food", Map.of("kcal", kcal));
    }

    @SafeVarargs
    private JsonNode log(TestUser user, Map<String, Object>... entries) {
        var result = api.post("/api/v1/entries", user.accessToken(), Map.of("entries", List.of(entries)));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
    }

    private static String id(JsonNode result) {
        return result.get("entries").get(0).get("id").stringValue();
    }
}
