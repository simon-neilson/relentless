package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.TestApi;
import app.relentless.support.TestApi.TestUser;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * The user's gym block as the design canvas shows it (Train page): Push, Pull, Legs, Upper and
 * Lower/Core for 4 weeks. Push is exactly as the block builder shows it (18 sets); the other
 * sessions' exercises come from the library screen, with plausible sets.
 */
final class TrainingFixture {

    record Item(String exercise, String rule, String step, int sets, int repMin, int repMax, Integer rest) {}

    static final Map<String, List<Item>> SESSIONS = new LinkedHashMap<>();

    static {
        SESSIONS.put(
                "Push",
                List.of(
                        new Item("Unilateral Bench Machine", "AS_SHOWN", "10", 4, 6, 10, 90),
                        new Item("Incline smith press", "AS_SHOWN", "2.5", 4, 6, 10, 90),
                        new Item("Cable flies flat", "AS_SHOWN", "3.5", 3, 8, 12, 60),
                        new Item("OH tricep cable extensions", "AS_SHOWN", "3.5", 4, 8, 12, 60),
                        new Item("Cable tricep pulldowns", "AS_SHOWN", "3.5", 3, 8, 12, 60)));
        SESSIONS.put(
                "Pull",
                List.of(
                        new Item("Iso lateral row", "AS_SHOWN", "10", 4, 6, 10, null),
                        new Item("Unilateral machine lat pull downs", "AS_SHOWN", "10", 4, 6, 10, null),
                        new Item("Offset pull-ups", "BODYWEIGHT_MINUS", "5", 3, 6, 10, null)));
        SESSIONS.put(
                "Legs",
                List.of(
                        new Item("Leg press", "AS_SHOWN", "5", 4, 8, 12, 120),
                        new Item("Hamstring bends", "BASE_PLUS", "5", 3, 8, 12, null)));
        SESSIONS.put(
                "Upper",
                List.of(
                        new Item("Machine decline press", "AS_SHOWN", "10", 4, 6, 10, null),
                        new Item("Iso lateral row", "AS_SHOWN", "10", 4, 6, 10, null)));
        SESSIONS.put(
                "Lower/Core", List.of(new Item("Bulgarian Split Squats (smith)", "EACH_SIDE", "5", 3, 6, 10, 120)));
    }

    final TestApi api;
    final TestUser user;
    final Map<String, String> exerciseIds = new LinkedHashMap<>();

    private TrainingFixture(TestApi api, TestUser user) {
        this.api = api;
        this.user = user;
    }

    /** A consented user with the library above. */
    static TrainingFixture library(TestApi api) {
        TrainingFixture fixture = new TrainingFixture(api, TrainingTestSupport.consentedUser(api));
        for (List<Item> items : SESSIONS.values()) {
            for (Item item : items) {
                fixture.exerciseIds.computeIfAbsent(item.exercise(), name -> {
                    Object[] extra = item.rule().equals("BASE_PLUS") ? new Object[] {"baseLoad", 50} : new Object[] {};
                    return TrainingTestSupport.exercise(api, fixture.user, name, item.rule(), item.step(), extra)
                            .get("id")
                            .stringValue();
                });
            }
        }
        return fixture;
    }

    /** The block request: the five sessions for 4 weeks. */
    Map<String, Object> blockRequest(String name) {
        List<Map<String, Object>> sessions = new ArrayList<>();
        SESSIONS.forEach((session, items) -> sessions.add(Map.of(
                "name", session, "exercises", items.stream().map(this::input).toList())));
        return Map.of("name", name, "weeks", 4, "sessions", sessions);
    }

    JsonNode createBlock(String name) {
        var result = api.post("/api/v1/blocks", user.accessToken(), blockRequest(name));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
    }

    String id(String exercise) {
        return exerciseIds.get(exercise);
    }

    private Map<String, Object> input(Item item) {
        Map<String, Object> input = new LinkedHashMap<>();
        input.put("exerciseId", exerciseIds.get(item.exercise()));
        input.put("sets", item.sets());
        input.put("repMin", item.repMin());
        input.put("repMax", item.repMax());
        if (item.rest() != null) {
            input.put("restSeconds", item.rest());
        }
        return input;
    }
}
