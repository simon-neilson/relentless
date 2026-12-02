package app.relentless.engagement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** The function registry (FR-ADM-04): every API route belongs to exactly one function. */
class FunctionRegistryTest {

    private final FunctionRegistry registry = new FunctionRegistry();

    @Test
    void everyApiRouteHasAFunction() throws Exception {
        JsonNode paths = JsonMapper.builder()
                .build()
                .readTree(Files.readString(Path.of("openapi.json"), StandardCharsets.UTF_8))
                .get("paths");
        List<String> missing = new ArrayList<>();
        for (String path : paths.propertyNames()) {
            for (String method : List.of("get", "post", "put", "patch", "delete")) {
                if (paths.get(path).has(method) && registry.match(method, path).isEmpty()) {
                    missing.add(method.toUpperCase() + " " + path);
                }
            }
        }
        assertThat(missing).as("routes with no function in usage/functions.yml").isEmpty();
    }

    @Test
    void everyAiAgentServesAFunction() throws Exception {
        List<String> missing = new ArrayList<>();
        for (String resource : List.of("ai/tasks.yml", "coach/tasks.yml")) {
            JsonNode tasks = YAMLMapper.builder()
                    .build()
                    .readTree(new ClassPathResource(resource).getInputStream())
                    .get("tasks");
            for (JsonNode task : tasks) {
                String key = task.get("key").stringValue();
                if (registry.forAgent(key).isEmpty()) {
                    missing.add(resource + ": " + key);
                }
            }
        }
        assertThat(missing).as("agents with no function in usage/functions.yml").isEmpty();
    }

    @Test
    void anAiCallTakesTheFunctionOfTheRequestItWasMadeIn() {
        AiFunctions functions = new AiFunctions(registry);
        assertThat(functions.of("assistant")).isEqualTo("log");
        assertThat(functions.of("briefing")).isEqualTo("coach");
        assertThat(functions.of("not_an_agent")).isNull();
        CurrentFunction.set("trends");
        try {
            assertThat(functions.of("ask")).isEqualTo("trends");
        } finally {
            CurrentFunction.clear();
        }
    }

    @Test
    void theFirstMatchingRuleWins() {
        assertThat(function("GET", "/api/v1/days/gaps")).isEqualTo("imports");
        assertThat(function("GET", "/api/v1/days/2026-12-01")).isEqualTo("today");
        assertThat(function("GET", "/api/v1/stats/days/2026-12-01/tiles")).isEqualTo("today");
        assertThat(function("GET", "/api/v1/stats/explain")).isEqualTo("trends");
        assertThat(function("POST", "/api/v1/exercises/import")).isEqualTo("imports");
        assertThat(function("GET", "/api/v1/exercises")).isEqualTo("training");
        assertThat(function("GET", "/api/v1/goals")).isEqualTo("goals");
    }

    @Test
    void whatThePersonDidntDoIsCountedButNotActive() {
        assertThat(registry.match("POST", "/api/v1/sync/health-connect")
                        .orElseThrow()
                        .active())
                .isFalse();
        assertThat(registry.match("POST", "/api/v1/auth/refresh").orElseThrow().active())
                .isFalse();
        assertThat(registry.match("GET", "/api/v1/admin/ai").orElseThrow().active())
                .isFalse();
        assertThat(registry.match("GET", "/api/v1/goals").orElseThrow().active())
                .isTrue();
    }

    @Test
    void aRouteNamingAnUnknownFunctionStopsTheAppStarting() {
        String yaml = """
                version: 1
                functions:
                  - { id: today, label: Today }
                routes:
                  - { route: "/api/v1/goals/**", function: goals }
                """;
        assertThatThrownBy(() -> new FunctionRegistry(new ByteArrayResource(yaml.getBytes(StandardCharsets.UTF_8))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("no known function");
    }

    private String function(String method, String path) {
        return registry.match(method, path).orElseThrow().function().id();
    }
}
