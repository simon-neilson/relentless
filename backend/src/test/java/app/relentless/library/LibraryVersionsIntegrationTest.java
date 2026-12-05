package app.relentless.library;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Versions on library items (FR-SYNC-02, FR-SYNC-05): a change raises an item's version, logging it
 * doesn't, and a change or removal made from an older copy, on another device, is refused rather than
 * written over the newer one. Made-up foods and figures.
 */
class LibraryVersionsIntegrationTest extends IntegrationTest {

    private static final String FOODS = "/api/v1/library/foods/";

    @Test
    void aChangeRaisesTheVersionAndAChangeFromAnOlderCopyIsRefused() {
        TestUser user = Consents.consentedUser(api);
        JsonNode food = created(api.post("/api/v1/library/foods", user.accessToken(), toast(200, null)));
        String id = food.get("id").stringValue();
        long first = food.get("version").longValue();

        var changed = api.put(FOODS + id, user.accessToken(), toast(220, first));
        assertThat(changed).hasStatusOk();
        long second = api.body(changed).get("version").longValue();
        assertThat(second).isGreaterThan(first);

        var stale = api.put(FOODS + id, user.accessToken(), toast(180, first));
        assertThat(stale).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(stale).get("reason").stringValue()).isEqualTo("CHANGED_ELSEWHERE");
        JsonNode kept = mine(user, "foods", id);
        assertThat(kept.get("kcal").decimalValue()).isEqualByComparingTo("220");
        assertThat(kept.get("version").longValue()).isEqualTo(second);
    }

    @Test
    void loggingAnItemLeavesItsVersionAlone() {
        TestUser user = Consents.consentedUser(api);
        JsonNode food = created(api.post("/api/v1/library/foods", user.accessToken(), toast(200, null)));
        String id = food.get("id").stringValue();
        long version = food.get("version").longValue();

        assertThat(api.post(FOODS + id + "/log", user.accessToken(), Map.of("occurredOn", "2026-11-20")))
                .hasStatus(HttpStatus.CREATED);

        // The other device's copy is still current: logging only counts a use.
        assertThat(api.put(FOODS + id, user.accessToken(), toast(210, version))).hasStatusOk();
    }

    @Test
    void aRemovalFromAnOlderCopyIsRefusedForEveryKindOfItem() {
        TestUser user = Consents.consentedUser(api);
        JsonNode meal = created(api.post(
                "/api/v1/library/meals",
                user.accessToken(),
                Map.of("name", "Usual lunch", "items", List.of(Map.of("description", "Soup", "kcal", 300)))));
        String mealId = meal.get("id").stringValue();
        long mealFirst = meal.get("version").longValue();
        assertThat(api.put(
                        "/api/v1/library/meals/" + mealId,
                        user.accessToken(),
                        Map.of("name", "Usual lunch", "items", List.of(Map.of("description", "Soup", "kcal", 320)))))
                .hasStatusOk();

        assertThat(api.delete(
                        "/api/v1/library/meals/" + mealId + "?expectedVersion=" + mealFirst, user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.delete(
                        "/api/v1/library/meals/" + mealId + "?expectedVersion=" + (mealFirst + 1),
                        user.accessToken(),
                        null))
                .hasStatus(HttpStatus.NO_CONTENT);

        JsonNode activity = created(api.post(
                "/api/v1/library/activities",
                user.accessToken(),
                Map.of("name", "Mowing", "type", "mowing", "basis", "PER_HOUR", "typicalActiveKcal", 300)));
        String activityId = activity.get("id").stringValue();
        long activityFirst = activity.get("version").longValue();
        var stale = api.put(
                "/api/v1/library/activities/" + activityId,
                user.accessToken(),
                Map.of(
                        "name", "Mowing",
                        "type", "mowing",
                        "basis", "PER_HOUR",
                        "typicalActiveKcal", 320,
                        "expectedVersion", activityFirst - 1));
        assertThat(stale).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.delete(
                        "/api/v1/library/activities/" + activityId + "?expectedVersion=" + activityFirst,
                        user.accessToken(),
                        null))
                .hasStatus(HttpStatus.NO_CONTENT);
    }

    private static Map<String, Object> toast(int kcal, Long expectedVersion) {
        Map<String, Object> food = new HashMap<>(Map.of("name", "Sourdough toast", "basis", "PER_PIECE", "kcal", kcal));
        if (expectedVersion != null) {
            food.put("expectedVersion", expectedVersion);
        }
        return food;
    }

    private JsonNode created(org.springframework.test.web.servlet.assertj.MvcTestResult result) {
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
    }

    private JsonNode mine(TestUser user, String kind, String id) {
        return api.body(api.get("/api/v1/library/" + kind, user.accessToken()))
                .get(kind)
                .valueStream()
                .filter(item -> item.get("id").stringValue().equals(id))
                .findFirst()
                .orElseThrow();
    }
}
