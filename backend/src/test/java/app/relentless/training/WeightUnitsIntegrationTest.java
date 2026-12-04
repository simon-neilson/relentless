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
 * Pounds and kilograms (FR-TRN-49, D63): a default for gym weights, an exercise's own unit, sets kept
 * as typed, the maths in kg, and relabelling with undo. Made-up names and figures.
 */
class WeightUnitsIntegrationTest extends IntegrationTest {

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void theProfileHasADefaultForGymWeightsAndBodyWeight() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        JsonNode profile = api.body(api.get("/api/v1/me", user.accessToken()));
        assertThat(profile.get("gymWeightUnit").stringValue()).isEqualTo("KG");
        assertThat(profile.get("bodyWeightUnit").stringValue()).isEqualTo("KG");

        var changed = api.patch("/api/v1/me", user.accessToken(), Map.of("gymWeightUnit", "LB"));
        assertThat(changed).hasStatusOk();
        assertThat(api.body(changed).get("gymWeightUnit").stringValue()).isEqualTo("LB");
        assertThat(api.body(changed).get("bodyWeightUnit").stringValue()).isEqualTo("KG");
    }

    @Test
    void anExerciseInPoundsKeepsItsSetsAsTypedAndCountsThemInKilograms() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        JsonNode pulldown =
                TrainingTestSupport.exercise(api, user, "Cable reach", "AS_SHOWN", "10", "weightUnit", "LB");
        assertThat(pulldown.get("weightUnit").stringValue()).isEqualTo("LB");
        assertThat(pulldown.get("ownWeightUnit").stringValue()).isEqualTo("LB");
        assertThat(pulldown.get("weightStep").decimalValue()).isEqualByComparingTo("10");
        String id = pulldown.get("id").stringValue();

        String workout = start(user, "Pull", now.minus(Duration.ofMinutes(60)));
        String entry = add(user, workout, id).get("exercises").get(0).get("id").stringValue();
        log(user, workout, entry, 1, Map.of("loadEntered", 15, "reps", 10, "unit", "LB"))
                .hasStatusOk();
        JsonNode done = finish(user, workout, now.minus(Duration.ofMinutes(20)));

        JsonNode card = done.get("exercises").get(0);
        assertThat(card.get("weightUnit").stringValue()).isEqualTo("LB");
        JsonNode set = card.get("sets").get(0);
        // Shown as typed, never 6.8 kg; counted in kg, exactly.
        assertThat(set.get("enteredAmount").decimalValue()).isEqualByComparingTo("15");
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("LB");
        assertThat(set.get("loadEntered").decimalValue()).isEqualByComparingTo("6.8039");
        assertThat(done.get("summary").get("byExercise").get(0).get("volume").decimalValue())
                .isEqualByComparingTo("68.04");

        JsonNode report = api.body(api.get("/api/v1/training/reports/exercises/" + id, user.accessToken()));
        assertThat(report.get("weightUnit").stringValue()).isEqualTo("LB");
        assertThat(report.get("setsInLb").intValue()).isEqualTo(1);
        JsonNode historySet = report.get("history").get(0).get("sets").get(0);
        assertThat(historySet.get("enteredAmount").decimalValue()).isEqualByComparingTo("15");
        assertThat(historySet.get("enteredUnit").stringValue()).isEqualTo("LB");
    }

    @Test
    void theNextSessionSuggestsInTheExercisesUnit() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        String id = TrainingTestSupport.exercise(api, user, "Plate push", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();
        // Done in kg, then the stack turns out to be in pounds.
        String first = start(user, "Push", now.minus(Duration.ofHours(30)));
        String entry = add(user, first, id).get("exercises").get(0).get("id").stringValue();
        log(user, first, entry, 1, Map.of("loadEntered", 60, "reps", 10)).hasStatusOk();
        finish(user, first, now.minus(Duration.ofHours(29)));
        assertThat(api.patch("/api/v1/exercises/" + id, user.accessToken(), Map.of("weightUnit", "LB")))
                .hasStatusOk();

        String second = start(user, "Push", now.minus(Duration.ofMinutes(30)));
        JsonNode card = add(user, second, id).get("exercises").get(0);
        assertThat(card.get("weightUnit").stringValue()).isEqualTo("LB");
        // The 2.5 kg step is 5 lb; 60 kg is 132.28 lb, on the step at 130 or 135.
        assertThat(card.get("weightStep").decimalValue()).isEqualByComparingTo("5");
        JsonNode suggestion = card.get("sets").get(0).get("suggestion");
        assertThat(suggestion.get("amount").decimalValue().remainder(new java.math.BigDecimal("5")))
                .isEqualByComparingTo("0");
        // The last set shows as it was typed: 60 kg.
        JsonNode last = card.get("sets").get(0).get("last");
        assertThat(last.get("enteredAmount").decimalValue()).isEqualByComparingTo("60");
        assertThat(last.get("enteredUnit").stringValue()).isEqualTo("KG");
    }

    @Test
    void setsTypedInTheWrongUnitAreRelabelledAndTheRelabelUndone() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        String id = TrainingTestSupport.exercise(api, user, "Stack row", "AS_SHOWN", "5")
                .get("id")
                .stringValue();
        String workout = start(user, "Pull", now.minus(Duration.ofMinutes(60)));
        String entry = add(user, workout, id).get("exercises").get(0).get("id").stringValue();
        log(user, workout, entry, 1, Map.of("loadEntered", 66, "reps", 10)).hasStatusOk();
        finish(user, workout, now.minus(Duration.ofMinutes(20)));

        var relabel = api.post("/api/v1/exercises/" + id + "/relabel-sets", user.accessToken(), Map.of("unit", "LB"));
        assertThat(relabel).hasStatusOk();
        JsonNode result = api.body(relabel);
        assertThat(result.get("setIds")).hasSize(1);
        assertThat(result.get("from").stringValue()).isEqualTo("KG");

        JsonNode set = historySet(user, id);
        assertThat(set.get("enteredAmount").decimalValue()).isEqualByComparingTo("66");
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("LB");
        assertThat(set.get("loadCounted").decimalValue()).isEqualByComparingTo("29.9371");

        Map<String, Object> undo = new HashMap<>();
        undo.put("unit", "KG");
        undo.put("setIds", List.of(result.get("setIds").get(0).stringValue()));
        assertThat(api.post("/api/v1/exercises/" + id + "/relabel-sets", user.accessToken(), undo))
                .hasStatusOk();
        set = historySet(user, id);
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("KG");
        assertThat(set.get("loadCounted").decimalValue()).isEqualByComparingTo("66");
    }

    @Test
    void theSetEditorRelabelsASetWithoutChangingItsNumber() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        String id = TrainingTestSupport.exercise(api, user, "Hinge press", "AS_SHOWN", "5")
                .get("id")
                .stringValue();
        String workout = start(user, "Legs", now.minus(Duration.ofMinutes(60)));
        String entry = add(user, workout, id).get("exercises").get(0).get("id").stringValue();
        log(user, workout, entry, 1, Map.of("loadEntered", 65, "reps", 10)).hasStatusOk();
        JsonNode done = finish(user, workout, now.minus(Duration.ofMinutes(20)));
        String setId = done.get("exercises").get(0).get("sets").get(0).get("id").stringValue();

        var relabelled = api.patch("/api/v1/sets/" + setId, user.accessToken(), Map.of("unit", "LB"));
        assertThat(relabelled).hasStatusOk();
        JsonNode set = api.body(relabelled).get("exercises").get(0).get("sets").get(0);
        assertThat(set.get("enteredAmount").decimalValue()).isEqualByComparingTo("65");
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("LB");

        // A new number with no unit stays in the set's unit.
        set = api.body(api.patch("/api/v1/sets/" + setId, user.accessToken(), Map.of("loadEntered", 70)))
                .get("exercises")
                .get(0)
                .get("sets")
                .get(0);
        assertThat(set.get("enteredAmount").decimalValue()).isEqualByComparingTo("70");
        assertThat(set.get("enteredUnit").stringValue()).isEqualTo("LB");
    }

    private JsonNode historySet(TestUser user, String exerciseId) {
        JsonNode report = api.body(api.get("/api/v1/training/reports/exercises/" + exerciseId, user.accessToken()));
        return report.get("history").get(0).get("sets").get(0);
    }

    private String start(TestUser user, String name, Instant at) {
        var result = api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of("id", UUID.randomUUID().toString(), "name", name, "startedAt", at.toString()));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result).get("id").stringValue();
    }

    private JsonNode add(TestUser user, String workout, String exercise) {
        var result = api.post(
                "/api/v1/workouts/" + workout + "/exercises",
                user.accessToken(),
                Map.of("exerciseId", exercise, "sets", 1));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }

    private org.springframework.test.web.servlet.assertj.MvcTestResultAssert log(
            TestUser user, String workout, String entry, int setNo, Map<String, Object> figures) {
        Map<String, Object> body = new HashMap<>(figures);
        body.put("id", UUID.randomUUID().toString());
        body.put("workoutExerciseId", entry);
        body.put("setNo", setNo);
        return assertThat(api.post("/api/v1/workouts/" + workout + "/sets", user.accessToken(), body));
    }

    private JsonNode finish(TestUser user, String workout, Instant at) {
        var result = api.post(
                "/api/v1/workouts/" + workout + "/finish", user.accessToken(), Map.of("endedAt", at.toString()));
        assertThat(result).hasStatusOk();
        return api.body(result);
    }
}
