package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/** Helpers shared by the training integration tests. */
final class TrainingTestSupport {

    private TrainingTestSupport() {}

    static TestUser consentedUser(TestApi api, String... kinds) {
        TestUser user = api.registerUser();
        List<String> granted =
                kinds.length == 0 ? List.of("TERMS", "PRIVACY", "HEALTH_DATA", "AI_PROCESSING") : List.of(kinds);
        List<Map<String, Object>> decisions = granted.stream()
                .map(kind -> Map.<String, Object>of("kind", kind, "action", "GRANT", "version", 1))
                .toList();
        assertThat(api.post("/api/v1/me/consents", user.accessToken(), Map.of("decisions", decisions)))
                .hasStatusOk();
        return user;
    }

    /** One field of each element of a JSON array, without descending into the elements. */
    static List<String> strings(JsonNode array, String field) {
        return array.valueStream().map(e -> e.get(field).stringValue()).toList();
    }

    /** The id of a system muscle, by key. */
    static UUID muscle(TestApi api, TestUser user, String key) {
        for (JsonNode group :
                api.body(api.get("/api/v1/muscles", user.accessToken())).get("groups")) {
            for (JsonNode muscle : group.get("muscles")) {
                if (muscle.get("key").stringValue().equals(key)) {
                    return UUID.fromString(muscle.get("id").stringValue());
                }
            }
        }
        throw new IllegalArgumentException(key);
    }

    /** Adds an exercise and returns it. */
    static JsonNode exercise(TestApi api, TestUser user, String name, String rule, String step, Object... extra) {
        java.util.Map<String, Object> body = new java.util.HashMap<>();
        body.put("name", name);
        body.put("equipment", "MACHINE");
        body.put("weightRule", rule);
        body.put("weightStep", step);
        for (int i = 0; i + 1 < extra.length; i += 2) {
            body.put((String) extra[i], extra[i + 1]);
        }
        var result = api.post("/api/v1/exercises", user.accessToken(), body);
        assertThat(result).hasStatus(org.springframework.http.HttpStatus.CREATED);
        return api.body(result);
    }
}
