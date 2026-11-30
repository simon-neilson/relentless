package app.relentless.ai;

import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;
import static org.assertj.core.api.Assertions.assertThat;

import com.anthropic.models.messages.ToolUnion;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Strict tool use within the API's per-request limits (§6.4). Over them, the API refuses the whole
 * request, which made every message on the Log tab fail.
 */
class ToolRegistryTest {

    @Test
    void countsOptionalAndUnionParametersAtEveryDepth() {
        Map<String, Object> item =
                object(properties(prop("name", string("Name")), prop("note", nullableString("Note"))), List.of("name"));
        Map<String, Object> schema = object(
                properties(
                        prop("when", nullableString("When")),
                        prop("items", ToolSchemas.array("Items", item)),
                        prop("extra", string("Extra"))),
                List.of("when", "items"));

        ToolRegistry.SchemaCost cost = ToolRegistry.SchemaCost.of(schema);

        assertThat(cost.optional()).isEqualTo(2);
        assertThat(cost.unions()).isEqualTo(2);
    }

    @Test
    void sendsToolsStrictOnlyWhileTheyFit() {
        List<AiTool> tools = List.of(tool("a_plain", 0), tool("b_big", 7), tool("c_small", 2), tool("d_plain", 0));

        Set<String> strict = ToolRegistry.strictWithinBudget(tools, new ToolRegistry.StrictBudget(20, 24, 8));

        // The simplest go first: 0 + 0 + 2 unions fit, and 7 more would be 9.
        assertThat(strict).containsExactlyInAnyOrder("a_plain", "d_plain", "c_small");
    }

    @Test
    void capsTheNumberOfStrictTools() {
        List<AiTool> tools = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            tools.add(tool("tool_%02d".formatted(i), 0));
        }

        assertThat(ToolRegistry.strictWithinBudget(tools)).hasSize(20).doesNotContain("tool_20", "tool_24");
    }

    @Test
    void keepsTheToolsInNameOrderWithTheSameSchemas() {
        ToolRegistry registry = new ToolRegistry(List.of(tool("b_big", 12), tool("a_plain", 0)));

        List<ToolUnion> sent = registry.sdkTools("assistant");

        assertThat(sent).extracting(t -> t.asTool().name()).containsExactly("a_plain", "b_big");
        assertThat(sent.get(0).asTool().strict()).contains(true);
        assertThat(sent.get(1).asTool().strict()).contains(false);
        assertThat(sent.get(1).asTool().inputSchema()._additionalProperties()).containsKey("additionalProperties");
    }

    /** A tool whose schema has this many nullable (union-typed) parameters. */
    private static AiTool tool(String name, int unions) {
        Map<String, Object> props = new java.util.LinkedHashMap<>();
        List<String> required = new ArrayList<>();
        for (int i = 0; i < unions; i++) {
            props.put("p" + i, nullableString("A value"));
            required.add("p" + i);
        }
        Map<String, Object> schema = object(props, required);
        return new AiTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "A test tool";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return schema;
            }

            @Override
            public Set<String> tasks() {
                return Set.of("assistant");
            }

            @Override
            public ToolResult run(ToolCall call) {
                throw new UnsupportedOperationException();
            }
        };
    }
}
