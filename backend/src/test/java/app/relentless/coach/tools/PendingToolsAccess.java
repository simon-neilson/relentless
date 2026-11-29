package app.relentless.coach.tools;

import app.relentless.coach.CoachTasks;
import java.util.List;
import tools.jackson.databind.json.JsonMapper;

/** Builds a toolbox outside Spring, for unit tests in other packages. */
public final class PendingToolsAccess {

    private PendingToolsAccess() {}

    public static CoachToolbox toolbox(List<CoachTool> tools, CoachTasks tasks, JsonMapper json) {
        List<CoachTool> all = new java.util.ArrayList<>(tools);
        all.add(new RaiseMedicalAlertTool(new app.relentless.coach.prompt.RedFlags(), json));
        return new CoachToolbox(all, new PendingTools(json), tasks, json);
    }
}
