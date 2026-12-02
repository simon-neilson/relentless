package app.relentless.ai.simulated;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.anthropic.core.ObjectMappers;
import com.anthropic.errors.AnthropicIoException;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class SimulatedClaudeTest {

    private static final SimulatedAiProperties QUICK = properties(0);

    @Test
    void prodRefusesToSimulate() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");

        assertThatThrownBy(() -> new SimulatedClaude(QUICK, prod))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("prod always calls Claude");
    }

    @Test
    void aStructuredTaskGetsAnAnswerThatFitsItsSchema() throws Exception {
        Map<String, Object> schema = Map.of(
                "type", "object",
                "required", List.of("kcal", "items", "kind", "when"),
                "properties",
                        Map.of(
                                "kcal", Map.of("type", "integer", "minimum", 50),
                                "items", Map.of("type", "array", "items", Map.of("$ref", "#/$defs/item")),
                                "kind", Map.of("enum", List.of("FOOD", "DRINK")),
                                "when", Map.of("type", List.of("string", "null"), "format", "date"),
                                "optional", Map.of("type", "string")),
                "$defs",
                        Map.of(
                                "item",
                                Map.of(
                                        "type", "object",
                                        "required", List.of("name"),
                                        "properties", Map.of("name", Map.of("type", "string")))));
        Map<String, Object> request = Map.of(
                "model",
                "claude-haiku-5-5",
                "output_config",
                Map.of("format", Map.of("type", "json_schema", "schema", schema)));
        List<String> streamed = new ArrayList<>();

        JsonNode message = ObjectMappers.jsonMapper().readTree(claude().respond(request, streamed::add));

        assertThat(message.get("model").asText()).isEqualTo("claude-haiku-5-5");
        assertThat(message.get("stop_reason").asText()).isEqualTo("end_turn");
        assertThat(message.get("usage").get("output_tokens").asInt()).isZero();
        String text = message.get("content").get(0).get("text").asText();
        assertThat(String.join("", streamed)).isEqualTo(text);
        JsonNode answer = ObjectMappers.jsonMapper().readTree(text);
        assertThat(answer.get("kcal").asInt()).isEqualTo(50);
        assertThat(answer.get("items").get(0).get("name").asText()).isEqualTo("Simulated");
        assertThat(answer.get("kind").asText()).isEqualTo("FOOD");
        assertThat(answer.get("when").asText()).matches("\\d{4}-\\d{2}-\\d{2}");
        assertThat(answer.has("optional")).isFalse();
    }

    @Test
    void anythingElseIsToldItsSimulated() throws Exception {
        JsonNode message =
                ObjectMappers.jsonMapper().readTree(claude().respond(Map.of("model", "claude-opus-5-5"), text -> {}));

        assertThat(message.get("content").get(0).get("text").asText()).isEqualTo(SimulatedClaude.REPLY);
    }

    @Test
    void failuresCanBeInjected() {
        SimulatedClaude failing = new SimulatedClaude(properties(1), new MockEnvironment());

        assertThatThrownBy(() -> failing.respond(Map.of("model", "claude-opus-5-5"), text -> {}))
                .isInstanceOf(AnthropicIoException.class);
    }

    private static SimulatedClaude claude() {
        return new SimulatedClaude(QUICK, new MockEnvironment());
    }

    private static SimulatedAiProperties properties(double failureRate) {
        return new SimulatedAiProperties(
                SimulatedAiProperties.Gateway.SIMULATED,
                new SimulatedAiProperties.Simulated(Duration.ZERO, 1000, failureRate));
    }
}
