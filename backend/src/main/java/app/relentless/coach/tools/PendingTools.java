package app.relentless.coach.tools;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.dataformat.yaml.YAMLMapper;

/**
 * Stand-ins for the tools other milestones provide, from {@code coach/pending-tools.yml}. Each
 * answers that its data isn't connected yet, so the coach says so instead of guessing (P3).
 */
// Every stand-in now has a real tool, which ConnectedTools puts ahead of it. The stand-in stays as
// the fallback if a real tool is removed.
@Component
final class PendingTools {

    static final String RESOURCE = "coach/pending-tools.yml";

    record Entry(String name, String owner, boolean citable, String description, Map<String, Object> inputSchema) {}

    record PendingFile(int version, Map<String, Object> windowSchema, List<Entry> tools) {}

    private final List<CoachTool> tools;
    private final Map<String, Boolean> citable = new java.util.HashMap<>();

    @Autowired
    PendingTools(JsonMapper json) {
        this(new ClassPathResource(RESOURCE), json);
    }

    PendingTools(Resource resource, JsonMapper json) {
        PendingFile file = read(resource);
        this.tools = file.tools().stream()
                .map(entry -> {
                    if (entry.name() == null || entry.description() == null || entry.inputSchema() == null) {
                        throw new IllegalStateException(
                                "Every tool in " + RESOURCE + " needs a name, description and inputSchema");
                    }
                    citable.put(entry.name(), entry.citable());
                    Map<String, Object> schema = withWindow(entry.inputSchema(), file.windowSchema());
                    return (CoachTool) new Pending(
                            new Entry(entry.name(), entry.owner(), entry.citable(), entry.description(), schema), json);
                })
                .toList();
    }

    /** Replaces each {@code "$window"} property with the shared window schema. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> withWindow(Map<String, Object> schema, Map<String, Object> window) {
        Map<String, Object> copy = new java.util.LinkedHashMap<>();
        schema.forEach((key, value) -> {
            if ("$window".equals(value)) {
                if (window == null) {
                    throw new IllegalStateException(RESOURCE + " uses $window but has no windowSchema");
                }
                copy.put(key, window);
            } else if (value instanceof Map<?, ?> nested) {
                copy.put(key, withWindow((Map<String, Object>) nested, window));
            } else {
                copy.put(key, value);
            }
        });
        return copy;
    }

    List<CoachTool> all() {
        return tools;
    }

    /**
     * Whether the real tool of this name returns figures the coach may quote. A stand-in itself never
     * does: its answer is that the data isn't connected.
     */
    boolean citableWhenConnected(String name) {
        return citable.getOrDefault(name, false);
    }

    private record Pending(Entry entry, JsonMapper json) implements CoachTool {

        @Override
        public String name() {
            return entry.name();
        }

        @Override
        public String description() {
            return entry.description();
        }

        @Override
        public Map<String, Object> inputSchema() {
            return entry.inputSchema();
        }

        @Override
        public boolean citable() {
            return false;
        }

        @Override
        public boolean placeholder() {
            return true;
        }

        @Override
        public ToolResult call(ToolCall call) {
            return ToolResult.ok(json.createObjectNode()
                    .put("available", false)
                    .put("reason", "This data isn't connected to the coach yet."));
        }
    }

    private static PendingFile read(Resource resource) {
        try (InputStream in = resource.getInputStream()) {
            return YAMLMapper.builder().build().readValue(in, PendingFile.class);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + RESOURCE, e);
        }
    }
}
