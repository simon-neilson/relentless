package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Logs whole sessions through the API, for the training integration tests. */
final class SessionLog {

    /** One set: entered load and reps. */
    record S(String load, int reps) {}

    static S s(String load, int reps) {
        return new S(load, reps);
    }

    private final TrainingFixture f;

    SessionLog(TrainingFixture f) {
        this.f = f;
    }

    JsonNode start(String templateId, int week, Instant at) {
        Map<String, Object> body = new HashMap<>();
        body.put("id", UUID.randomUUID().toString());
        body.put("sessionTemplateId", templateId);
        body.put("weekNo", week);
        body.put("startedAt", at.toString());
        var result = f.api.post("/api/v1/workouts", f.user.accessToken(), body);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return f.api.body(result);
    }

    JsonNode set(JsonNode workout, int exerciseIndex, int setNo, S set) {
        return set(workout, exerciseIndex, setNo, set, Map.of());
    }

    JsonNode set(JsonNode workout, int exerciseIndex, int setNo, S set, Map<String, Object> extra) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", UUID.randomUUID().toString());
        body.put(
                "workoutExerciseId",
                workout.get("exercises").get(exerciseIndex).get("id").stringValue());
        body.put("setNo", setNo);
        body.put("loadEntered", set.load());
        body.put("reps", set.reps());
        body.putAll(extra);
        var result =
                f.api.post("/api/v1/workouts/" + workout.get("id").stringValue() + "/sets", f.user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return f.api.body(result);
    }

    JsonNode finish(JsonNode workout, Instant at) {
        var result = f.api.post(
                "/api/v1/workouts/" + workout.get("id").stringValue() + "/finish",
                f.user.accessToken(),
                Map.of("endedAt", at.toString()));
        assertThat(result).hasStatusOk();
        return f.api.body(result);
    }

    /** Starts, logs every exercise's sets in order and finishes 58 minutes later. */
    JsonNode session(String templateId, int week, Instant at, List<List<S>> exercises) {
        JsonNode workout = start(templateId, week, at);
        for (int e = 0; e < exercises.size(); e++) {
            for (int n = 0; n < exercises.get(e).size(); n++) {
                workout = set(workout, e, n + 1, exercises.get(e).get(n));
            }
        }
        return finish(workout, at.plus(Duration.ofMinutes(58)));
    }
}
