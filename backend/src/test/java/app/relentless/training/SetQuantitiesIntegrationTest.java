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
 * A set records what its exercise says (FR-TRN-40): weight and reps beside a timed exercise, totals
 * by quantity, the headline total against last time, and no record where neither way is better.
 * Made-up names and figures.
 */
class SetQuantitiesIntegrationTest extends IntegrationTest {

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void aSessionMixesATimedExerciseWithAWeightedOneAndAddsUpEachQuantity() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        String press = TrainingTestSupport.exercise(api, user, "Glide press", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();
        JsonNode hold = exercise(user, "Still hold", List.of("TIME"), null);
        // An exercise with nothing said starts from its type's quantities: weight and reps here.
        JsonNode pressItem = api.body(api.get("/api/v1/exercises/" + press, user.accessToken()));
        assertThat(pressItem.get("records").toString()).isEqualTo("[\"WEIGHT\",\"REPS\"]");
        assertThat(hold.get("records").toString()).isEqualTo("[\"TIME\"]");

        String id = start(user, "Mixed", now.minus(Duration.ofMinutes(50)));
        JsonNode workout = add(user, id, press);
        workout = add(user, id, hold.get("id").stringValue());
        String pressEntry = workout.get("exercises").get(0).get("id").stringValue();
        String holdEntry = workout.get("exercises").get(1).get("id").stringValue();

        log(user, id, pressEntry, 1, Map.of("loadEntered", 40, "reps", 8)).hasStatusOk();
        // A timed set needs its time, and nothing else.
        log(user, id, holdEntry, 1, Map.of("reps", 8)).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        log(user, id, holdEntry, 1, Map.of("durationSeconds", 45)).hasStatusOk();
        log(user, id, holdEntry, 2, Map.of("durationSeconds", 60, "loadEntered", 10))
                .hasStatusOk();

        JsonNode done = finish(user, id, now.minus(Duration.ofMinutes(10)));
        JsonNode holdCard = done.get("exercises").get(1);
        assertThat(holdCard.get("records").toString()).isEqualTo("[\"TIME\"]");
        JsonNode set = holdCard.get("sets").get(1);
        assertThat(set.get("durationSeconds").intValue()).isEqualTo(60);
        // Only what the exercise records is kept, and no weight is suggested for it.
        assertThat(set.get("loadEntered").isNull()).isTrue();
        assertThat(set.get("reps").isNull()).isTrue();
        assertThat(holdCard.get("sets").get(0).get("suggestion").isNull()).isTrue();

        JsonNode summary = done.get("summary");
        assertThat(summary.get("sets").intValue()).isEqualTo(3);
        assertThat(summary.get("quantities").get("seconds").intValue()).isEqualTo(105);
        // Volume is weight and reps only.
        assertThat(summary.get("byExercise").get(0).get("volume").doubleValue()).isEqualTo(320);
        // No record comes from the timed sets.
        for (JsonNode record : summary.get("records")) {
            assertThat(
                            record.get("exerciseId").isNull()
                                    ? ""
                                    : record.get("exerciseId").stringValue())
                    .isNotEqualTo(hold.get("id").stringValue());
        }
    }

    @Test
    void theHeadlineTotalIsBeatenOrNotAndNeitherWayBetterSetsNoRecord() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        api.get("/api/v1/session-categories", user.accessToken());
        UUID category = UUID.randomUUID();
        ownerJdbc().update("""
                insert into app.session_category (id, user_id, key, name, burns_energy, exercise)
                values (?, ?, 'roaming', decode('00', 'hex') || convert_to('Roaming', 'UTF8'), true, true)
                """, category, user.id());
        UUID dash = UUID.randomUUID();
        ownerJdbc().update("""
                insert into app.session_type (id, user_id, category_id, key, name, set_records, totals,
                                              headline_total, better)
                values (?, ?, ?, 'dash', decode('00', 'hex') || convert_to('Dash', 'UTF8'), '{distance,time}',
                        decode('00', 'hex') || convert_to('[{"key": "distance_km", "name": "Distance", "unit": "km",
                           "from": "DISTANCE", "report": "SUM"}]', 'UTF8'),
                        decode('00', 'hex') || convert_to('distance_km', 'UTF8'), 'MORE')
                """, dash, user.id(), category);
        UUID drift = UUID.randomUUID();
        ownerJdbc().update("""
                insert into app.session_type (id, user_id, category_id, key, name, set_records, better)
                values (?, ?, ?, 'drift', decode('00', 'hex') || convert_to('Drift', 'UTF8'), '{weight,reps}', 'NEITHER')
                """, drift, user.id(), category);

        // An exercise of the type starts from its quantities.
        JsonNode stride = exercise(user, "Stride", null, dash);
        assertThat(stride.get("records").toString()).isEqualTo("[\"TIME\",\"DISTANCE\"]");

        // Two sessions of the type: the second is compared on its headline total, distance.
        JsonNode first = session(user, "Dash", dash, stride.get("id").stringValue(), 3, 1200);
        assertThat(first.get("summary").get("headline").get("value").doubleValue())
                .isEqualTo(3.6);
        JsonNode second = session(user, "Dash", dash, stride.get("id").stringValue(), 2, 2000);
        JsonNode headline = second.get("summary").get("headline");
        assertThat(headline.get("key").stringValue()).isEqualTo("distance_km");
        assertThat(headline.get("value").doubleValue()).isEqualTo(4.0);
        assertThat(headline.get("previousValue").doubleValue()).isEqualTo(3.6);
        assertThat(headline.get("better").stringValue()).isEqualTo("MORE");
        assertThat(second.get("summary").get("quantities").get("meters").doubleValue())
                .isEqualTo(4000);
        // Its entry carries the distance, so the type's distance total counts it.
        JsonNode entry = api.body(api.get(
                "/api/v1/entries/"
                        + second.get("summary").get("activityEntryId").stringValue(),
                user.accessToken()));
        assertThat(entry.get("activity").get("distanceKm").doubleValue()).isEqualTo(4.0);

        // Where neither way is better, a bigger session sets no record and isn't compared.
        String press = TrainingTestSupport.exercise(api, user, "Sway press", "AS_SHOWN", "2.5")
                .get("id")
                .stringValue();
        weighted(user, "Drift", drift, press, 30, now.minus(Duration.ofHours(30)));
        JsonNode bigger = weighted(user, "Drift", drift, press, 50, now.minus(Duration.ofHours(4)));
        assertThat(bigger.get("summary").get("percentChange").isNull()).isTrue();
        for (JsonNode record : bigger.get("summary").get("records")) {
            assertThat(record.get("kind").stringValue()).isNotEqualTo("SESSION_VOLUME");
        }
    }

    private JsonNode session(TestUser user, String name, UUID type, String exercise, int sets, int meters) {
        Instant at = now.minus(Duration.ofHours(sets == 3 ? 30 : 4));
        String id = start(user, name, at);
        ownerJdbc().update("update app.workout_session set session_type_id = ? where id = ?::uuid", type, id);
        String entry = add(user, id, exercise).get("exercises").get(0).get("id").stringValue();
        for (int n = 1; n <= sets; n++) {
            log(user, id, entry, n, Map.of("distanceMeters", meters, "durationSeconds", meters / 4))
                    .hasStatusOk();
        }
        return finish(user, id, at.plus(Duration.ofMinutes(40)));
    }

    private JsonNode weighted(TestUser user, String name, UUID type, String exercise, int load, Instant at) {
        String id = start(user, name, at);
        ownerJdbc().update("update app.workout_session set session_type_id = ? where id = ?::uuid", type, id);
        String entry = add(user, id, exercise).get("exercises").get(0).get("id").stringValue();
        log(user, id, entry, 1, Map.of("loadEntered", load, "reps", 8)).hasStatusOk();
        return finish(user, id, at.plus(Duration.ofMinutes(30)));
    }

    private JsonNode exercise(TestUser user, String name, List<String> records, UUID type) {
        Map<String, Object> body = new HashMap<>();
        body.put("name", name);
        body.put("equipment", "OTHER");
        body.put("weightRule", "AS_SHOWN");
        body.put("weightStep", 1);
        if (records != null) {
            body.put("records", records);
        }
        if (type != null) {
            body.put("sessionTypeId", type.toString());
        }
        var result = api.post("/api/v1/exercises", user.accessToken(), body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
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
