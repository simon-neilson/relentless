package app.relentless;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.core.util.DefaultIndenter;
import tools.jackson.core.util.DefaultPrettyPrinter;
import tools.jackson.core.util.Separators;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * Keeps {@code openapi.json}, the committed copy of the OpenAPI document, in step with the code
 * (SPEC §11.3). API changes then show up in review as a diff to that file, and the Flutter client is
 * generated from it (SPEC §8.2).
 *
 * <p>When the API changes on purpose, regenerate the file with {@value #REGENERATE} and commit it.
 */
class OpenApiSpecIntegrationTest extends IntegrationTest {

    static final String REGENERATE = "./mvnw test -Dtest=OpenApiSpecIntegrationTest -Dopenapi.update=true";

    /** The committed copy. Tests run in {@code backend/}. */
    private static final Path COMMITTED = Path.of("openapi.json");

    /** What the code produces now, kept after every run so it can be diffed against the committed copy. */
    private static final Path GENERATED = Path.of("target", "openapi.json");

    private static final DefaultIndenter INDENTER = new DefaultIndenter("  ", "\n");

    /** Two-space indents, {@code "name": value}, one array element per line and {@code \n} line ends on every OS. */
    private static final DefaultPrettyPrinter PRETTY = new DefaultPrettyPrinter(Separators.createDefaultInstance()
                    .withObjectNameValueSpacing(Separators.Spacing.AFTER)
                    .withObjectEmptySeparator("")
                    .withArrayEmptySeparator(""))
            .withObjectIndenter(INDENTER)
            .withArrayIndenter(INDENTER);

    @Test
    void theCommittedSpecMatchesTheCode() throws IOException {
        MvcTestResult result = api.get("/v3/api-docs", null);
        assertThat(result).hasStatusOk();
        String generated = canonical(api.body(result));
        Files.createDirectories(GENERATED.getParent());
        Files.writeString(GENERATED, generated, StandardCharsets.UTF_8);

        if (Boolean.getBoolean("openapi.update")) {
            Files.writeString(COMMITTED, generated, StandardCharsets.UTF_8);
            return;
        }

        String committed = Files.exists(COMMITTED)
                ? Files.readString(COMMITTED, StandardCharsets.UTF_8).replace("\r\n", "\n")
                : "";
        assertThat(committed)
                .withFailMessage("""
                        backend/openapi.json does not match the API the code serves.
                        %s
                        The spec the code serves now is in backend/target/openapi.json.
                        If the change is intended, regenerate the committed copy from backend/ and commit it:

                            %s
                        """, firstDifference(committed, generated), REGENERATE)
                .isEqualTo(generated);
    }

    /**
     * The spec with every object's keys sorted, and the top-level tags sorted by name, so the file only
     * changes when the API does, not when springdoc happens to meet the controllers in another order.
     * Other arrays keep their order, which can matter (parameters, for example).
     */
    private String canonical(JsonNode spec) {
        JsonNode canonical = sorted(spec);
        if (canonical.get("tags") instanceof ArrayNode tags) {
            List<JsonNode> byName = new ArrayList<>();
            tags.forEach(byName::add);
            byName.sort(Comparator.comparing(tag -> tag.get("name").stringValue()));
            tags.removeAll().addAll(byName);
        }
        return json.writer().with(PRETTY).writeValueAsString(canonical) + "\n";
    }

    private static JsonNode sorted(JsonNode node) {
        if (node.isObject()) {
            ObjectNode copy = JsonNodeFactory.instance.objectNode();
            node.properties().stream()
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(property -> copy.set(property.getKey(), sorted(property.getValue())));
            return copy;
        }
        if (node.isArray()) {
            ArrayNode copy = JsonNodeFactory.instance.arrayNode();
            node.forEach(element -> copy.add(sorted(element)));
            return copy;
        }
        return node;
    }

    private static String firstDifference(String committed, String generated) {
        if (committed.isEmpty()) {
            return "There is no committed copy yet.";
        }
        String[] was = committed.split("\n", -1);
        String[] now = generated.split("\n", -1);
        int line = 0;
        while (line < was.length && line < now.length && was[line].equals(now[line])) {
            line++;
        }
        return "First difference at line %d:%n  committed: %s%n  generated: %s"
                .formatted(line + 1, lineOrEnd(was, line), lineOrEnd(now, line));
    }

    private static String lineOrEnd(String[] lines, int index) {
        return index < lines.length ? lines[index].strip() : "(end of file)";
    }
}
