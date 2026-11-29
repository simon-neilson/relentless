package app.relentless.ai;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import com.anthropic.models.messages.ToolUnion;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * Every tool Claude can call, and which tasks get which (§6.4). A task's tools are always offered
 * in the same order, by name, so the prompt cache's prefix stays the same (§6.3).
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
        return sdkTools.computeIfAbsent(
                task,
                t -> forTask(t).stream()
                        .map(tool -> ToolUnion.ofTool(toSdk(tool)))
                        .toList());
    }

    @SuppressWarnings("unchecked")
    static Tool toSdk(AiTool tool) {
        Map<String, Object> schema = tool.inputSchema();
        Map<String, Object> properties = (Map<String, Object>) schema.get("properties");
        Tool.InputSchema.Properties.Builder props = Tool.InputSchema.Properties.builder();
        properties.forEach((name, s) -> props.putAdditionalProperty(name, JsonValue.from(s)));
        return Tool.builder()
                .name(tool.name())
                .description(tool.description())
                .strict(true)
                .inputSchema(Tool.InputSchema.builder()
                        .properties(props.build())
                        .required((List<String>) schema.get("required"))
                        .putAdditionalProperty("additionalProperties", JsonValue.from(false))
                        .build())
                .build();
    }
}
