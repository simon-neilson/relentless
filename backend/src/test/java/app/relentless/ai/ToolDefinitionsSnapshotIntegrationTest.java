package app.relentless.ai;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A characterization test for every tool Claude can call: its description, the tasks it serves and
 * its input schema, compared with a committed snapshot. Claude sees exactly these, so a refactor of
 * where the tools are defined can't change them unnoticed. When a tool changes on purpose,
 * regenerate the snapshot with {@value #REGENERATE}.
 */
class ToolDefinitionsSnapshotIntegrationTest extends IntegrationTest {

    static final String REGENERATE = "./mvnw test -Dtest=ToolDefinitionsSnapshotIntegrationTest -Dsnapshot.update=true";

    private static final Path SNAPSHOT = Path.of("src/test/resources/ai/tool-definitions-snapshot.json");

    /** What the code defines now, kept after every run so it can be diffed against the snapshot. */
    private static final Path ACTUAL = Path.of("target/tool-definitions-snapshot.json");

    @Autowired
    private List<AiTool> tools;

    @Test
    void everyToolMatchesTheSnapshot() throws IOException {
        Map<String, Object> byName = new TreeMap<>();
        tools.stream()
                .sorted(Comparator.comparing(AiTool::name))
                .forEach(tool -> byName.put(
                        tool.name(),
                        Map.of(
                                "description", tool.description(),
                                "tasks", tool.tasks().stream().sorted().toList(),
                                "inputSchema", tool.inputSchema())));
        String actual =
                json.writer().withDefaultPrettyPrinter().writeValueAsString(canonical(json.valueToTree(byName))) + "\n";
        Files.createDirectories(ACTUAL.getParent());
        Files.writeString(ACTUAL, actual, StandardCharsets.UTF_8);
        if (Boolean.getBoolean("snapshot.update") || !Files.exists(SNAPSHOT)) {
            Files.createDirectories(SNAPSHOT.getParent());
            Files.writeString(SNAPSHOT, actual, StandardCharsets.UTF_8);
        }
        String expected = Files.readString(SNAPSHOT, StandardCharsets.UTF_8).replace("\r\n", "\n");
        assertThat(actual)
                .withFailMessage(
                        "A tool's definition changed. If that's intended, regenerate the snapshot from backend/:%n%n    %s",
                        REGENERATE)
                .isEqualTo(expected);
    }

    /**
     * The definitions with every object's keys sorted, and required fields sorted too: some schemas
     * list them from a set or map, in no set order, and the order means nothing to Claude.
     */
    private static JsonNode canonical(JsonNode node) {
        if (node.isObject()) {
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            node.properties().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(p -> copy.set(
                            p.getKey(),
                            p.getKey().equals("required") && p.getValue().isArray()
                                    ? sortedNames(p.getValue())
                                    : canonical(p.getValue())));
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            node.forEach(element -> copy.add(canonical(element)));
            return copy;
        }
        return node;
    }

    private static ArrayNode sortedNames(JsonNode names) {
        ArrayNode sorted = JsonNodeFactory.instance.arrayNode();
        names.valueStream().map(JsonNode::asString).sorted().forEach(sorted::add);
        return sorted;
    }
}
