package app.relentless.ai;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolUnion;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Every tool Claude can call, and which tasks get which (§6.4). A task's tools are always offered
 * in the same order, by name, so the prompt cache's prefix stays the same (§6.3).
 *
 * <p>Every schema is written for strict tool use, but the API caps how much strict schema one
 * request may carry, and refuses the whole request (a 400) when it's over. So each task's tools are
 * sent with {@code strict: true} only while they fit within {@link StrictBudget}, simplest first.
 * The rest are sent as ordinary tools with the same schema; their services check the input anyway,
 * and an invalid call goes back to Claude as an error it can correct.
 */
@Component
public final class ToolRegistry {

    private final Map<String, AiTool> byName = new HashMap<>();
    private final Map<String, List<ToolUnion>> sdkTools = new ConcurrentHashMap<>();

    ToolRegistry(List<AiTool> tools) {
        for (AiTool tool : tools) {
            if (!tool.name().matches("[a-z][a-z0-9_]{0,63}")) {
                throw new IllegalStateException("Tool name " + tool.name() + " must be lower case and underscores");
            }
            if (byName.put(tool.name(), tool) != null) {
                throw new IllegalStateException("Two tools are called " + tool.name());
            }
        }
    }

    public List<AiTool> forTask(String task) {
        return byName.values().stream()
                .filter(t -> t.tasks().contains(task))
                .sorted(Comparator.comparing(AiTool::name))
                .toList();
    }

    public Optional<AiTool> find(String task, String name) {
        return Optional.ofNullable(byName.get(name)).filter(t -> t.tasks().contains(task));
    }

    /** The task's tools as the SDK sends them, built once. */
    List<ToolUnion> sdkTools(String task) {
        return sdkTools.computeIfAbsent(task, t -> {
            List<AiTool> tools = forTask(t);
            Set<String> strict = strictWithinBudget(tools);
            return tools.stream()
                    .map(tool -> ToolUnion.ofTool(toSdk(tool, strict.contains(tool.name()))))
                    .toList();
        });
    }

    /**
     * Strict tool use's limits for one request. The API documents at most 20 strict tools, 24
     * optional parameters and 16 parameters with union types (a type list such as {@code ["string",
     * "null"]}, or {@code anyOf}) across all strict schemas. It also has an undocumented limit on the
     * size of the grammar they compile to, so unions are held to half the documented 16.
     */
    record StrictBudget(int tools, int optional, int unions) {
        static final StrictBudget API = new StrictBudget(20, 24, 8);
    }

    /** What a schema costs against {@link StrictBudget}. */
    record SchemaCost(int optional, int unions) {

        static SchemaCost of(Map<String, Object> schema) {
            int[] counts = new int[2];
            count(schema, counts);
            return new SchemaCost(counts[0], counts[1]);
        }

        private static void count(Object node, int[] counts) {
            if (node instanceof Map<?, ?> map) {
                if (map.get("type") instanceof List<?> || map.containsKey("anyOf")) {
                    counts[1]++;
                }
                if (map.get("properties") instanceof Map<?, ?> properties) {
                    List<?> required = map.get("required") instanceof List<?> r ? r : List.of();
                    for (Object name : properties.keySet()) {
                        if (!required.contains(name)) {
                            counts[0]++;
                        }
                    }
                }
                map.values().forEach(value -> count(value, counts));
            } else if (node instanceof List<?> list) {
                list.forEach(value -> count(value, counts));
            }
        }
    }

    /** The tools sent strict: the cheapest first, then by name, while they fit the budget. */
    static Set<String> strictWithinBudget(List<AiTool> tools) {
        return strictWithinBudget(tools, StrictBudget.API);
    }

    static Set<String> strictWithinBudget(List<AiTool> tools, StrictBudget budget) {
        record Costed(AiTool tool, SchemaCost cost) {}
        List<Costed> costed = new ArrayList<>();
        for (AiTool tool : tools) {
            costed.add(new Costed(tool, SchemaCost.of(tool.inputSchema())));
        }
        costed.sort(Comparator.comparingInt(
                        (Costed c) -> c.cost().unions() + c.cost().optional())
                .thenComparing(c -> c.tool().name()));
        Set<String> strict = new HashSet<>();
        int optional = 0;
        int unions = 0;
        for (Costed c : costed) {
            if (strict.size() < budget.tools()
                    && optional + c.cost().optional() <= budget.optional()
                    && unions + c.cost().unions() <= budget.unions()) {
                strict.add(c.tool().name());
                optional += c.cost().optional();
                unions += c.cost().unions();
            }
        }
        return strict;
    }

    static Tool toSdk(AiTool tool) {
        return toSdk(tool, true);
    }

    @SuppressWarnings("unchecked")
    static Tool toSdk(AiTool tool, boolean strict) {
        Map<String, Object> schema = tool.inputSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        Tool.InputSchema.Properties.Builder props = Tool.InputSchema.Properties.builder();
        properties.forEach((name, s) -> props.putAdditionalProperty(name, JsonValue.from(s)));
        return Tool.builder()
                .name(tool.name())
                .description(tool.description())
                .strict(strict)
                .inputSchema(Tool.InputSchema.builder()
                        .properties(props.build())
                        .required((List<String>) schema.get("required"))
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build())
                .build();
    }
}
