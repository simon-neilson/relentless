package app.relentless.coach.tools;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTaskSettings;
import app.relentless.coach.CoachTasks;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The tools each coaching task may call, and running them.
 *
 * <p>A real tool replaces a placeholder of the same name, so other milestones' tools take over as
 * they land: the coach's own tool beans first, then {@link ConnectedTools}, then the stand-ins. Every tool a task lists must exist, or the app doesn't start.
 */
@Component
public final class CoachToolbox {

    private static final Logger log = LoggerFactory.getLogger(CoachToolbox.class);

    private final Map<String, CoachTool> byName = new LinkedHashMap<>();
    private final JsonMapper json;

    CoachToolbox(
            List<CoachTool> tools, ConnectedTools connected, PendingTools pending, CoachTasks tasks, JsonMapper json) {
        this.json = json;
        for (CoachTool tool : tools) {
            add(tool);
        }
        // Other milestones' tools fill the names no coach tool bean has, ahead of the stand-ins.
        for (CoachTool tool : connected.all()) {
            byName.putIfAbsent(tool.name(), tool);
        }
        for (CoachTool tool : pending.all()) {
            add(tool);
        }
        for (CoachTask task : CoachTask.values()) {
            for (String name : tasks.get(task).tools()) {
                if (!byName.containsKey(name)) {
                    throw new IllegalStateException("Task " + task.key() + " lists the unknown tool " + name);
                }
            }
        }
    }

    /** The names of the tools whose results are figures the coach may quote (FR-COACH-06). */
    public List<String> citableNames() {
        return byName.values().stream()
                .filter(CoachTool::citable)
                .map(CoachTool::name)
                .toList();
    }

    /** The task's tools, in the order its settings list them (SPEC §6.3). */
    public List<CoachTool> forTask(CoachTaskSettings settings) {
        return settings.tools().stream().map(byName::get).toList();
    }

    /**
     * Runs one tool call. A failure goes back to Claude as an error result rather than ending the run;
     * its details stay in the logs, which never hold the input (NFR-OBS-01).
     */
    public ToolResult execute(CoachTool tool, ToolCall call, StatRefs refs) {
        ToolResult result;
        try {
            result = tool.call(call);
        } catch (RuntimeException e) {
            log.warn("Coach tool {} failed: {}", tool.name(), e.getClass().getSimpleName());
            return ToolResult.error(message("The tool failed. Carry on without it."));
        }
        if (!result.error() && tool.citable() && result.content() instanceof ObjectNode content) {
            return ToolResult.ok(refs.register(tool.name(), call.input(), content));
        }
        return result;
    }

    JsonNode message(String text) {
        return json.createObjectNode().put("error", text);
    }

    private void add(CoachTool tool) {
        CoachTool existing = byName.get(tool.name());
        if (existing == null || (existing.placeholder() && !tool.placeholder())) {
            byName.put(tool.name(), tool);
        } else if (!tool.placeholder() && !existing.placeholder()) {
            throw new IllegalStateException("Two coach tools are called " + tool.name());
        }
    }
}
