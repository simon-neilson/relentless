package app.relentless.coach.tools;

import app.relentless.coach.CoachTask;
import app.relentless.coach.CoachTasks;
import app.relentless.coach.prompt.RedFlags;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import tools.jackson.databind.json.JsonMapper;

/** Builds a toolbox outside Spring, for unit tests in other packages. */
public final class PendingToolsAccess {

    private PendingToolsAccess() {}

    /**
     * The given tools, the real medical alert tool and the stand-ins, plus a no-op for any other tool
     * a task lists, such as one that needs the database. A unit test then needs to know only the
     * tools it's about, however many tools the tasks gain.
     */
    public static CoachToolbox toolbox(List<CoachTool> tools, CoachTasks tasks, JsonMapper json) {
        List<CoachTool> all = new ArrayList<>(tools);
        all.add(new RaiseMedicalAlertTool(new RedFlags(), json));
        PendingTools pending = new PendingTools(json);
        Set<String> present = new LinkedHashSet<>();
        all.forEach(tool -> present.add(tool.name()));
        pending.all().forEach(tool -> present.add(tool.name()));
        for (CoachTask task : CoachTask.values()) {
            for (String name : tasks.get(task).tools()) {
                if (present.add(name)) {
                    all.add(noOp(name, json));
                }
            }
        }
        return new CoachToolbox(all, pending, tasks, json);
    }

    private static CoachTool noOp(String name, JsonMapper json) {
        return new CoachTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return "Not used in this test";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return Map.of("type", "object", "properties", Map.of(), "required", List.of());
            }

            @Override
            public ToolResult call(ToolCall call) {
                return ToolResult.ok(json.createObjectNode());
            }
        };
    }
}
