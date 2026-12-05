package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Plates and warm-ups (FR-TRN-20, D65): your plates and the warm-up ramp as settings, the bar an
 * exercise is loaded on, and warm-ups planned before the working sets that leave them lined up with
 * last time's. Made-up names and figures.
 */
class PlatesAndWarmupsIntegrationTest extends IntegrationTest {

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void yourPlatesAndTheRampAreSettingsThatTakeOnlyListsOfTheirKind() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        JsonNode settings = api.body(api.get("/api/v1/settings", user.accessToken()));
        assertThat(setting(settings, "training.plates.kg").get("type").stringValue())
                .isEqualTo("NUMBERS");
        assertThat(numbers(setting(settings, "training.plates.lb").get("value")))
                .containsExactly(45.0, 35.0, 25.0, 10.0, 5.0, 2.5);
        JsonNode ramp = setting(settings, "training.warmupRamp").get("value");
        assertThat(ramp).hasSize(4);
        assertThat(ramp.get(0).get("percent").intValue()).isZero();
        assertThat(ramp.get(0).get("reps").intValue()).isEqualTo(10);

        JsonNode changed = api.body(api.patch(
                "/api/v1/settings",
                user.accessToken(),
                Map.of(
                        "training.plates.kg",
                        List.of(20, 10, 5, 2.5),
                        "training.warmupRamp",
                        List.of(Map.of("percent", 0, "reps", 8), Map.of("percent", 60, "reps", 4)))));
        assertThat(numbers(setting(changed, "training.plates.kg").get("value"))).containsExactly(20.0, 10.0, 5.0, 2.5);
        assertThat(setting(changed, "training.warmupRamp").get("value")).hasSize(2);

        assertThat(api.patch("/api/v1/settings", user.accessToken(), Map.of("training.plates.kg", List.of(20, -5))))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.patch("/api/v1/settings", user.accessToken(), Map.of("training.plates.kg", 20)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.patch(
                        "/api/v1/settings",
                        user.accessToken(),
                        Map.of("training.warmupRamp", List.of(Map.of("percent", 120, "reps", 1)))))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void anExerciseKeepsItsBarInItsOwnUnit() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        JsonNode press = TrainingTestSupport.exercise(api, user, "Rack press", "AS_SHOWN", "2.5");
        String id = press.get("id").stringValue();
        assertThat(press.get("barLoad").isNull()).isTrue();

        JsonNode changed = api.body(api.patch("/api/v1/exercises/" + id, user.accessToken(), Map.of("barLoad", 15)));
        assertThat(changed.get("barLoad").decimalValue()).isEqualByComparingTo("15");

        // Its session card carries the bar too.
        String workout = start(user, "Press", now.minus(Duration.ofMinutes(30)));
        JsonNode card = add(user, workout, id, 3).get("exercises").get(0);
        assertThat(card.get("barLoad").decimalValue()).isEqualByComparingTo("15");
        assertThat(card.get("warmupSets").intValue()).isZero();
    }

    @Test
    void warmUpsPlannedBeforeTheWorkingSetsLeaveThemLinedUpWithLastTime() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        String id = TrainingTestSupport.exercise(api, user, "Rack squat", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();
        String first = start(user, "Legs", now.minus(Duration.ofHours(50)));
        String firstEntry =
                add(user, first, id, 2).get("exercises").get(0).get("id").stringValue();
        log(user, first, firstEntry, 1, 80, 5);
        log(user, first, firstEntry, 2, 82.5, 5);
        finish(user, first, now.minus(Duration.ofHours(49)));

        String today = start(user, "Legs", now.minus(Duration.ofMinutes(30)));
        String entry = add(user, today, id, 2).get("exercises").get(0).get("id").stringValue();
        var planned = api.patch(
                "/api/v1/workouts/" + today + "/exercises/" + entry,
                user.accessToken(),
                Map.of("plannedSets", 4, "warmupSets", 2));
        assertThat(planned).hasStatusOk();
        JsonNode card = api.body(planned).get("exercises").get(0);
        assertThat(card.get("warmupSets").intValue()).isEqualTo(2);
        JsonNode rows = card.get("sets");
        assertThat(rows).hasSize(4);
        // The warm-ups are warm-ups, with nothing from last time beside them.
        for (int i = 0; i < 2; i++) {
            assertThat(rows.get(i).get("kind").stringValue()).isEqualTo("WARMUP");
            assertThat(rows.get(i).get("last").isNull()).isTrue();
        }
        // Set 3 is last time's set 1, and set 4 its set 2.
        assertThat(rows.get(2).get("kind").isNull()).isTrue();
        assertThat(rows.get(2).get("last").get("loadEntered").decimalValue()).isEqualByComparingTo("80");
        assertThat(rows.get(3).get("last").get("loadEntered").decimalValue()).isEqualByComparingTo("82.5");
        // They aren't sets to beat.
        assertThat(api.body(planned).get("setsPlanned").intValue()).isEqualTo(2);

        // Logged as warm-ups, they still don't count.
        Map<String, Object> warm = new HashMap<>(Map.of("loadEntered", 40, "reps", 5, "kind", "WARMUP"));
        log(user, today, entry, 1, warm);
        JsonNode after = api.body(api.get("/api/v1/workouts/" + today, user.accessToken()));
        assertThat(after.get("exercises").get(0).get("setsDone").intValue()).isZero();
        assertThat(after.get("exercises")
                        .get(0)
                        .get("sets")
                        .get(2)
                        .get("last")
                        .get("loadEntered")
                        .decimalValue())
                .isEqualByComparingTo("80");

        // More warm-ups than sets is refused.
        assertThat(api.patch(
                        "/api/v1/workouts/" + today + "/exercises/" + entry,
                        user.accessToken(),
                        Map.of("warmupSets", 5)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    private static JsonNode setting(JsonNode response, String key) {
        for (JsonNode s : response.get("settings")) {
            if (s.get("key").stringValue().equals(key)) {
                return s;
            }
        }
        throw new AssertionError("No setting " + key);
    }

    private static List<Double> numbers(JsonNode list) {
        List<Double> out = new java.util.ArrayList<>();
        list.forEach(n -> out.add(n.doubleValue()));
        return out;
    }

    private String start(TestUser user, String name, Instant at) {
        var result = api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of("id", UUID.randomUUID().toString(), "name", name, "startedAt", at.toString()));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode add(TestUser user, String workout, String exercise, int sets) {
        var result = api.post(
                "/api/v1/workouts/" + workout + "/exercises",
                user.accessToken(),
                Map.of("exerciseId", exercise, "sets", sets));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private void log(TestUser user, String workout, String entry, int setNo, double load, int reps) {
        log(user, workout, entry, setNo, Map.of("loadEntered", load, "reps", reps));
    }

    private void log(TestUser user, String workout, String entry, int setNo, Map<String, Object> figures) {
        Map<String, Object> body = new HashMap<>(figures);
        body.put("id", UUID.randomUUID().toString());
        body.put("workoutExerciseId", entry);
        body.put("setNo", setNo);
        assertThat(api.post("/api/v1/workouts/" + workout + "/sets", user.accessToken(), body))
                .hasStatusOk();
    }

    private void finish(TestUser user, String workout, Instant at) {
        assertThat(api.post(
                        "/api/v1/workouts/" + workout + "/finish",
                        user.accessToken(),
                        Map.of("endedAt", at.toString())))
                .hasStatusOk();
    }
}
