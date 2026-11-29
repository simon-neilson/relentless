package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** The features' read tools in the registry (SPEC §6.4), with schemas strict tool use accepts. */
class ReadToolsIntegrationTest extends IntegrationTest {

    private static final List<String> BOUNDS =
            List.of("minimum", "maximum", "exclusiveMinimum", "exclusiveMaximum", "minLength", "maxLength");

    @Autowired
    private ToolRegistry registry;

    @Test
    void theAssistantGetsEveryReadTool() {
        assertThat(registry.forTask("assistant"))
                .extracting(AiTool::name)
                .contains(
                        "get_day",
                        "get_entries",
                        "get_stats",
                        "get_trend",
                        "get_program",
                        "get_session",
                        "compare_sessions",
                        "get_block_grid",
                        "get_exercise_history",
                        "get_muscle_volume",
                        "get_sync_status");
    }

    @Test
    void everyToolSchemaIsStrict() {
        for (AiTool tool : registry.forTask("assistant")) {
            assertStrict(tool.name(), tool.inputSchema());
            // The SDK takes it as it is.
            assertThat(ToolRegistry.toSdk(tool).strict()).contains(true);
        }
    }

    @Test
    void strictClosesObjectsAndDropsBounds() {
        Map<String, Object> strict = ToolSchemas.strict(Map.of(
                "type",
                "object",
                "properties",
                Map.of(
                        "weeks", Map.of("type", "integer", "minimum", 1, "maximum", 52),
                        "window", Map.of("type", "object", "properties", Map.of("days", Map.of("type", "integer"))))));

        assertThat(strict).containsEntry("additionalProperties", false).containsEntry("required", List.of());
        assertStrict("example", strict);
    }

    @SuppressWarnings("unchecked")
    private static void assertStrict(String tool, Map<String, Object> schema) {
        for (String bound : BOUNDS) {
            assertThat(schema).as(tool + " " + bound).doesNotContainKey(bound);
        }
        if ("object".equals(schema.get("type"))) {
            assertThat(schema).as(tool + " closed").containsEntry("additionalProperties", false);
        }
        schema.values().forEach(value -> {
            if (value instanceof Map<?, ?> map) {
                if (map.containsKey("type") || map.containsKey("properties")) {
                    assertStrict(tool, (Map<String, Object>) map);
                } else {
                    map.values().stream()
                            .filter(Map.class::isInstance)
                            .forEach(p -> assertStrict(tool, (Map<String, Object>) p));
                }
            }
        });
    }
}
