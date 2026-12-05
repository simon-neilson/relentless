package app.relentless.sessions;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.Consents;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Your categories in the menu, and your main type (FR-TRN-46, D48). */
class SessionMenuIntegrationTest extends IntegrationTest {

    private static final String CATEGORIES = "/api/v1/session-categories";
    private static final String MENU = CATEGORIES + "/menu";

    @Test
    void aNewAccountsMenuIsEmptyAndNothingIsAssumed() {
        TestUser user = Consents.consentedUser(api);

        JsonNode menu = get(user, MENU);

        assertThat(menu.get("categories")).isEmpty();
        assertThat(menu.get("mainTypeId").isNull()).isTrue();
    }

    @Test
    void theMenuIsWhatYouChoseInYourOrderWithYourMainType() {
        TestUser user = Consents.consentedUser(api);
        JsonNode all = get(user, CATEGORIES);
        JsonNode first = all.get("categories").get(1);
        JsonNode second = all.get("categories").get(0);
        String firstMain = first.get("types").get(0).get("id").stringValue();

        JsonNode menu = put(
                user,
                List.of(
                        entry(first.get("id").stringValue(), firstMain),
                        entry(second.get("id").stringValue(), null)));

        assertThat(menu.get("arranged").booleanValue()).isTrue();
        assertThat(menu.get("categories").findValuesAsString("categoryId"))
                .containsExactly(first.get("id").stringValue(), second.get("id").stringValue());
        assertThat(menu.get("mainTypeId").stringValue()).isEqualTo(firstMain);
        // A main type must be the category's own.
        String otherType = second.get("types").get(0).get("id").stringValue();
        assertThat(api.put(
                        MENU,
                        user.accessToken(),
                        Map.of("categories", List.of(entry(first.get("id").stringValue(), otherType)))))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        // A category you add a type to joins the menu at the end.
        JsonNode added = post(user, CATEGORIES, Map.of("name", "Kitecraft", "burnsEnergy", false, "exercise", false));
        String kite = category(added, "Kitecraft").get("id").stringValue();
        post(user, CATEGORIES + "/" + kite + "/types", Map.of("name", "Line work"));
        assertThat(get(user, MENU).get("categories").findValuesAsString("categoryId"))
                .containsExactly(first.get("id").stringValue(), second.get("id").stringValue(), kite);

        // Taking everything out leaves nothing, and nothing joins by itself.
        put(user, List.of());
        logSessionOn(
                user, typeId(user, "Kitecraft", "Line work"), LocalDate.now().minusDays(1));
        assertThat(get(user, MENU).get("categories")).isEmpty();
    }

    @Test
    void untilYouArrangeItTheMenuFollowsWhatYouDoTheBusiestFirst() {
        TestUser user = Consents.consentedUser(api);
        JsonNode one = post(user, CATEGORIES, Map.of("name", "Kitecraft", "burnsEnergy", false, "exercise", false));
        String kite = category(one, "Kitecraft").get("id").stringValue();
        JsonNode two = post(user, CATEGORIES, Map.of("name", "Driftcraft", "burnsEnergy", false, "exercise", false));
        String drift = category(two, "Driftcraft").get("id").stringValue();
        // Adding a type puts its category in the menu; clearing it after stands for an account from
        // before menus, which has never arranged one.
        post(user, CATEGORIES + "/" + kite + "/types", Map.of("name", "Line work"));
        post(user, CATEGORIES + "/" + drift + "/types", Map.of("name", "Raft tying"));
        post(user, CATEGORIES + "/" + drift + "/types", Map.of("name", "Sail mending"));
        clearMenu(user);
        LocalDate today = LocalDate.now();
        logSessionOn(user, typeId(user, "Kitecraft", "Line work"), today.minusDays(3));
        logSessionOn(user, typeId(user, "Driftcraft", "Raft tying"), today.minusDays(3));
        logSessionOn(user, typeId(user, "Driftcraft", "Sail mending"), today.minusDays(2));
        logSessionOn(user, typeId(user, "Driftcraft", "Sail mending"), today.minusDays(1));

        JsonNode menu = get(user, MENU);

        assertThat(menu.get("arranged").booleanValue()).isFalse();
        assertThat(menu.get("categories").findValuesAsString("categoryId")).containsExactly(drift, kite);
        assertThat(menu.get("mainTypeId").stringValue()).isEqualTo(typeId(user, "Driftcraft", "Sail mending"));
    }

    private void clearMenu(TestUser user) {
        ownerJdbc()
                .update(
                        "update app.session_category set menu_position = null, menu_hidden = false where user_id = ?",
                        user.id());
    }

    private String typeId(TestUser user, String category, String type) {
        for (JsonNode t : category(get(user, CATEGORIES), category).get("types")) {
            if (t.get("name").stringValue().equals(type)) {
                return t.get("id").stringValue();
            }
        }
        throw new AssertionError("No type " + type);
    }

    private void logSessionOn(TestUser user, String typeId, LocalDate day) {
        Map<String, Object> activity = new HashMap<>();
        activity.put("type", "made_up_session");
        activity.put("durationMin", 20);
        activity.put("sessionTypeId", typeId);
        api.post(
                "/api/v1/entries",
                user.accessToken(),
                Map.of(
                        "entries",
                        List.of(Map.of(
                                "kind",
                                "ACTIVITY",
                                "occurredOn",
                                day.toString(),
                                "description",
                                "A session",
                                "activity",
                                activity))));
    }

    private static Map<String, Object> entry(String categoryId, String mainTypeId) {
        Map<String, Object> entry = new HashMap<>();
        entry.put("categoryId", categoryId);
        entry.put("mainTypeId", mainTypeId);
        return entry;
    }

    private JsonNode put(TestUser user, List<Map<String, Object>> categories) {
        var result = api.put(MENU, user.accessToken(), Map.of("categories", new ArrayList<>(categories)));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode get(TestUser user, String path) {
        var result = api.get(path, user.accessToken());
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private JsonNode post(TestUser user, String path, Map<String, Object> body) {
        var result = api.post(path, user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    /** A person's own category, by name: its key is random. */
    private static JsonNode category(JsonNode all, String name) {
        for (JsonNode c : all.get("categories")) {
            if (c.get("name").stringValue().equals(name)) {
                return c;
            }
        }
        throw new AssertionError("No category " + name);
    }
}
