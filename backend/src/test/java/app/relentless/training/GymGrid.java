package app.relentless.training;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Exercise names from the user's gym block grid, as they appear on the design canvas (Train page)
 * and in the spec's examples, grouped by session.
 */
final class GymGrid {

    static final Map<String, List<String>> SESSIONS = new LinkedHashMap<>();

    static {
        SESSIONS.put(
                "Push",
                List.of(
                        "Unilateral Bench Machine",
                        "Incline smith press",
                        "Cable flies flat",
                        "OH tricep cable extensions",
                        "Cable tricep pulldowns"));
        SESSIONS.put("Pull", List.of("Iso lateral row", "Unilateral machine lat pull downs", "Offset pull-ups"));
        SESSIONS.put("Legs", List.of("Leg press", "Hamstring bends", "Bulgarian Split Squats (smith)"));
        SESSIONS.put("Upper", List.of("Machine decline press", "Unilateral Bench Machine", "Offset pull-ups"));
        SESSIONS.put("Lower/Core", List.of("Bulgarian Split Squats (smith)", "Leg press"));
    }

    private GymGrid() {}

    static Map<String, Object> importRequest() {
        return Map.of(
                "sessions",
                SESSIONS.entrySet().stream()
                        .map(e -> Map.of("name", e.getKey(), "exercises", e.getValue()))
                        .toList());
    }

    static Set<String> distinctNames() {
        Set<String> names = new LinkedHashSet<>();
        SESSIONS.values().forEach(names::addAll);
        return names;
    }
}
