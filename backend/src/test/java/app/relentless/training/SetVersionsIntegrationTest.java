package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * Versions on logged sets (FR-SYNC-02, FR-SYNC-05): every change raises a set's version, and a change
 * made from an older copy, on another device, is refused rather than written over the newer one.
 * Made-up names and figures.
 */
class SetVersionsIntegrationTest extends IntegrationTest {

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);

    @Test
    void eachChangeRaisesTheVersionAndAChangeFromAnOlderCopyIsRefused() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        Logged logged = logOne(user);
        long first = logged.set().get("version").longValue();

        JsonNode changed = firstSet(api.body(api.patch(
                "/api/v1/sets/" + logged.setId(), user.accessToken(), Map.of("reps", 9, "expectedVersion", first))));
        long second = changed.get("version").longValue();
        assertThat(second).isGreaterThan(first);
        assertThat(changed.get("reps").intValue()).isEqualTo(9);

        // The other device still holds the first copy: its change is refused, and the set keeps 9.
        var stale = api.patch(
                "/api/v1/sets/" + logged.setId(), user.accessToken(), Map.of("reps", 7, "expectedVersion", first));
        assertThat(stale).hasStatus(HttpStatus.CONFLICT);
        assertThat(api.body(stale).get("reason").stringValue()).isEqualTo("CHANGED_ELSEWHERE");
        JsonNode saved = firstSet(api.body(api.get("/api/v1/workouts/" + logged.workout(), user.accessToken())));
        assertThat(saved.get("reps").intValue()).isEqualTo(9);
        assertThat(saved.get("version").longValue()).isEqualTo(second);
    }

    @Test
    void aChangeWithoutAVersionStillGoes() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        Logged logged = logOne(user);

        var change = api.patch("/api/v1/sets/" + logged.setId(), user.accessToken(), Map.of("reps", 11));

        assertThat(change).hasStatusOk();
        assertThat(firstSet(api.body(change)).get("reps").intValue()).isEqualTo(11);
    }

    @Test
    void loggingOverASetAndRemovingItAreCheckedToo() {
        TestUser user = TrainingTestSupport.consentedUser(api);
        Logged logged = logOne(user);
        long first = logged.set().get("version").longValue();
        assertThat(api.patch("/api/v1/sets/" + logged.setId(), user.accessToken(), Map.of("reps", 6)))
                .hasStatusOk();

        Map<String, Object> again = Map.of(
                "id",
                logged.setId(),
                "workoutExerciseId",
                logged.entry(),
                "setNo",
                1,
                "loadEntered",
                50,
                "reps",
                5,
                "expectedVersion",
                first);
        assertThat(api.post("/api/v1/workouts/" + logged.workout() + "/sets", user.accessToken(), again))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.delete("/api/v1/sets/" + logged.setId() + "?expectedVersion=" + first, user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);

        JsonNode kept = firstSet(api.body(api.get("/api/v1/workouts/" + logged.workout(), user.accessToken())));
        assertThat(kept.get("id").stringValue()).isEqualTo(logged.setId());
        assertThat(kept.get("reps").intValue()).isEqualTo(6);
    }

    private record Logged(String workout, String entry, String setId, JsonNode set) {}

    private Logged logOne(TestUser user) {
        String exercise = TrainingTestSupport.exercise(api, user, "Hinge press", "AS_SHOWN", "5")
                .get("id")
                .stringValue();
        var started = api.post(
                "/api/v1/workouts",
                user.accessToken(),
                Map.of(
                        "id",
                        UUID.randomUUID().toString(),
                        "name",
                        "Legs",
                        "startedAt",
                        now.minus(Duration.ofMinutes(30)).toString()));
        assertThat(started).hasStatus(HttpStatus.CREATED);
        String workout = api.body(started).get("id").stringValue();
        var added = api.post(
                "/api/v1/workouts/" + workout + "/exercises",
                user.accessToken(),
                Map.of("exerciseId", exercise, "sets", 1));
        assertThat(added).hasStatusOk();
        String entry = api.body(added).get("exercises").get(0).get("id").stringValue();
        String setId = UUID.randomUUID().toString();
        var logged = api.post(
                "/api/v1/workouts/" + workout + "/sets",
                user.accessToken(),
                Map.of("id", setId, "workoutExerciseId", entry, "setNo", 1, "loadEntered", 50, "reps", 8));
        assertThat(logged).hasStatusOk();
        return new Logged(workout, entry, setId, firstSet(api.body(logged)));
    }

    private static JsonNode firstSet(JsonNode view) {
        return view.get("exercises").get(0).get("sets").get(0);
    }
}
