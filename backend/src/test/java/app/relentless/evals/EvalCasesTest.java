package app.relentless.evals;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** The evaluation cases are well formed, so a broken case shows up in CI without calling Claude. */
class EvalCasesTest {

    private static Set<String> sectionTypes() throws IOException {
        Set<String> types = new HashSet<>();
        YAMLMapper.builder()
                .build()
                .readTree(Path.of("src", "main", "resources", "context", "section-templates.yml")
                        .toFile())
                .path("sections")
                .forEach(section -> types.add(section.path("type").asString()));
        return types;
    }

    @Test
    void everyCaseHasAnIdATaskAnInputAndExpectations() throws IOException {
        List<JsonNode> cases = new ArrayList<>();
        try (Stream<Path> files = Files.list(Path.of("..", "evals", "cases"))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".yml")).toList()) {
                YAMLMapper.builder()
                        .build()
                        .readTree(file.toFile())
                        .path("cases")
                        .valueStream()
                        .forEach(cases::add);
            }
        }
        assertThat(cases).hasSizeGreaterThan(5);
        Set<String> ids = new HashSet<>();
        Set<String> sectionTypes = sectionTypes();
        for (JsonNode c : cases) {
            assertThat(ids.add(c.path("id").asString("")))
                    .as("unique id " + c.path("id"))
                    .isTrue();
            assertThat(c.path("task").asString("")).isIn("assistant", "backfill", "photo");
            assertThat(c.path("input").asString("")).isNotBlank();
            assertThat(c.path("expect").isObject()).as(c.path("id").asString()).isTrue();
            if (c.path("expect").has("alert")) {
                assertThat(c.path("expect").get("alert").asString())
                        .as(c.path("id").asString())
                        .isIn("URGENT", "SEE_DOCTOR", "any", "none");
            }
            if (c.path("photo").asBoolean(false)) {
                assertThat(c.path("task").asString())
                        .as(c.path("id").asString())
                        .isEqualTo("photo");
            }
            c.path("setup")
                    .path("context")
                    .propertyNames()
                    .forEach(type -> assertThat(sectionTypes)
                            .as(c.path("id").asString() + " context section")
                            .contains(type));
        }
    }
}
