package app.relentless.training;

import static app.relentless.training.TrainingTestSupport.consentedUser;
import static app.relentless.training.TrainingTestSupport.exercise;
import static app.relentless.training.TrainingTestSupport.strings;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** The starter exercise library and the split templates (FR-TRN-02, FR-TRN-23). */
class ExerciseCatalogIntegrationTest extends IntegrationTest {

    private static final String CATALOG = "/api/v1/exercises/catalog";
    private static final String TEMPLATES = "/api/v1/blocks/templates";

    @Autowired
    private ExerciseCatalog catalog;

    @Test
    void everyStarterExerciseHasMusclesTheDatabaseKnows() {
        TestUser user = consentedUser(api);

        JsonNode body = api.body(api.get(CATALOG, user.accessToken()));
        JsonNode starters = body.get("exercises");

        assertThat(starters.size()).isEqualTo(catalog.all().size()).isGreaterThan(80);
        assertThat(body.get("credit").stringValue()).contains("free-exercise-db");
        for (JsonNode e : starters) {
            ExerciseCatalog.Entry entry =
                    catalog.find(e.get("key").stringValue()).orElseThrow();
            assertThat(e.get("muscles").size())
                    .as(entry.key())
                    .isEqualTo(entry.primaryMuscles().size()
                            + entry.secondaryMuscles().size());
        }
        Set<String> groups = new HashSet<>();
        starters.forEach(e -> groups.add(e.get("muscles").get(0).get("groupKey").stringValue()));
        assertThat(groups).containsExactlyInAnyOrder("chest", "back", "shoulders", "arms", "legs", "core");
    }

    @Test
    void enteringOneSideAtATimeKeepsTheStarterRule() {
        TestUser user = consentedUser(api);
        assertThat(api.patch("/api/v1/settings", user.accessToken(), Map.of("training.pairsEnteredAs", "eachSide")))
                .hasStatusOk();

        JsonNode raise = api.body(api.post(CATALOG + "/lateral_raise", user.accessToken(), Map.of()));
        assertThat(raise.get("weightRule").stringValue()).isEqualTo("DUMBBELL_PAIR");
        JsonNode fly = api.body(api.post(CATALOG + "/cable_fly", user.accessToken(), Map.of()));
        assertThat(fly.get("weightRule").stringValue()).isEqualTo("EACH_SIDE");
        assertThat(fly.get("notes").stringValue()).isEqualTo("Enter one stack's weight; both sides are counted.");
    }

    @Test
    void addingAStarterExerciseCopiesItIntoYourLibraryOnce() {
        TestUser user = consentedUser(api);

        var added = api.post(CATALOG + "/lateral_raise", user.accessToken(), Map.of());
        assertThat(added).hasStatusOk();
        JsonNode raise = api.body(added);
        assertThat(raise.get("name").stringValue()).isEqualTo("Dumbbell Lateral Raise");
        assertThat(raise.get("equipment").stringValue()).isEqualTo("DUMBBELL");
        // Both dumbbells are entered together and counted as entered (training.pairsEnteredAs).
        assertThat(raise.get("weightRule").stringValue()).isEqualTo("AS_SHOWN");
        assertThat(raise.get("notes").stringValue()).isEqualTo(ExerciseService.BOTH_TOGETHER_NOTE);
        assertThat(raise.get("reviewed").booleanValue()).isTrue();
        assertThat(raise.get("catalogKey").stringValue()).isEqualTo("lateral_raise");
        assertThat(raise.get("defaultRestSeconds").intValue()).isEqualTo(90);
        assertThat(strings(raise.get("muscles"), "key")).containsExactly("side_delts");

        JsonNode again = api.body(api.post(CATALOG + "/lateral_raise", user.accessToken(), Map.of()));
        assertThat(again.get("id").stringValue()).isEqualTo(raise.get("id").stringValue());
        assertThat(strings(api.body(api.get(CATALOG, user.accessToken())).get("exercises"), "key"))
                .doesNotContain("lateral_raise");
        assertThat(api.post(CATALOG + "/no_such_lift", user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void anExerciseYouAlreadyHaveByNameOrAliasStandsInForTheStarterOne() {
        TestUser user = consentedUser(api);
        JsonNode own = exercise(api, user, "leg press", "AS_SHOWN", "5");
        JsonNode rdl = exercise(api, user, "Stiff legs", "AS_SHOWN", "2.5", "aliases", List.of("RDL"));

        List<String> starters =
                strings(api.body(api.get(CATALOG, user.accessToken())).get("exercises"), "key");
        assertThat(starters).doesNotContain("leg_press", "romanian_deadlift").contains("hack_squat");

        JsonNode press = api.body(api.post(CATALOG + "/leg_press", user.accessToken(), Map.of()));
        assertThat(press.get("id").stringValue()).isEqualTo(own.get("id").stringValue());
        assertThat(press.get("name").stringValue()).isEqualTo("leg press");
        assertThat(press.get("catalogKey").stringValue()).isEqualTo("leg_press");
        assertThat(api.body(api.post(CATALOG + "/romanian_deadlift", user.accessToken(), Map.of()))
                        .get("id")
                        .stringValue())
                .isEqualTo(rdl.get("id").stringValue());
    }

    @Test
    void theStandardSplitsAreOffered() {
        TestUser user = consentedUser(api);

        JsonNode templates = api.body(api.get(TEMPLATES, user.accessToken())).get("templates");

        assertThat(strings(templates, "name"))
                .startsWith("Push/Pull/Legs + Upper/Lower", "Push/Pull/Legs", "Upper/Lower", "Full Body");
        JsonNode pplul = templates.get(0);
        assertThat(strings(pplul.get("sessions"), "name")).containsExactly("Push", "Pull", "Legs", "Upper", "Lower");
        assertThat(pplul.get("sessions").get(0).get("exercises").get(0).stringValue())
                .isEqualTo("Bench Press");
    }

    @Test
    void aSplitFillsInABlockNamedAfterItReadyToEditAndSave() {
        TestUser user = consentedUser(api);
        JsonNode own = exercise(api, user, "Flat bench", "AS_SHOWN", "2.5", "aliases", List.of("Bench Press"));

        var drafted = api.post(TEMPLATES + "/ppl/draft", user.accessToken(), Map.of());
        assertThat(drafted).hasStatusOk();
        JsonNode draft = api.body(drafted);

        assertThat(draft.get("name").stringValue()).isEqualTo("Push/Pull/Legs");
        assertThat(draft.get("weeks").intValue()).isEqualTo(4);
        assertThat(strings(draft.get("sessions"), "name")).containsExactly("Push", "Pull", "Legs");
        JsonNode bench = draft.get("sessions").get(0).get("exercises").get(0);
        assertThat(bench.get("exerciseId").stringValue())
                .isEqualTo(own.get("id").stringValue());
        assertThat(bench.get("sets").intValue()).isEqualTo(4);
        assertThat(bench.get("restSeconds").intValue()).isEqualTo(180);
        JsonNode raise = draft.get("sessions").get(0).get("exercises").get(3);
        assertThat(raise.get("exerciseName").stringValue()).isEqualTo("Dumbbell Lateral Raise");
        assertThat(raise.get("restSeconds").isNull()).isTrue();
        assertThat(raise.get("defaultRestSeconds").intValue()).isEqualTo(90);

        // Nothing is saved yet, and drafting again reuses the exercises it added.
        assertThat(api.body(api.get("/api/v1/blocks", user.accessToken()))
                        .get("blocks")
                        .size())
                .isZero();
        int library = api.body(api.get("/api/v1/exercises", user.accessToken()))
                .get("exercises")
                .size();
        api.post(TEMPLATES + "/ppl/draft", user.accessToken(), Map.of());
        assertThat(api.body(api.get("/api/v1/exercises", user.accessToken()))
                        .get("exercises")
                        .size())
                .isEqualTo(library);

        var saved = api.post("/api/v1/blocks", user.accessToken(), asBlock(draft));
        assertThat(saved).hasStatus(HttpStatus.CREATED);
        assertThat(api.body(saved).get("name").stringValue()).isEqualTo("Push/Pull/Legs");
    }

    @Test
    void everySplitDrafts() {
        TestUser user = consentedUser(api);
        for (JsonNode template :
                api.body(api.get(TEMPLATES, user.accessToken())).get("templates")) {
            String key = template.get("key").stringValue();
            assertThat(api.post(TEMPLATES + "/" + key + "/draft", user.accessToken(), Map.of()))
                    .as(key)
                    .hasStatusOk();
        }
        assertThat(api.post(TEMPLATES + "/nope/draft", user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void draftingNeedsConsentToStoreHealthInformation() {
        TestUser user = consentedUser(api, "TERMS", "PRIVACY");
        assertThat(api.post(TEMPLATES + "/ppl/draft", user.accessToken(), Map.of()))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(api.post(CATALOG + "/squat", user.accessToken(), Map.of())).hasStatus(HttpStatus.FORBIDDEN);
    }

    private static Map<String, Object> asBlock(JsonNode draft) {
        List<Map<String, Object>> sessions = new ArrayList<>();
        for (JsonNode s : draft.get("sessions")) {
            List<Map<String, Object>> items = new ArrayList<>();
            for (JsonNode e : s.get("exercises")) {
                Map<String, Object> item = new HashMap<>();
                item.put("exerciseId", e.get("exerciseId").stringValue());
                item.put("sets", e.get("sets").intValue());
                item.put("repMin", e.get("repMin").intValue());
                item.put("repMax", e.get("repMax").intValue());
                if (!e.get("restSeconds").isNull()) {
                    item.put("restSeconds", e.get("restSeconds").intValue());
                }
                items.add(item);
            }
            sessions.add(Map.of("name", s.get("name").stringValue(), "exercises", items));
        }
        return Map.of(
                "name",
                draft.get("name").stringValue(),
                "weeks",
                draft.get("weeks").intValue(),
                "sessions",
                sessions);
    }
}
