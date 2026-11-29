package app.relentless.coach.proposals;

import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.context.targets.TargetProposal;
import app.relentless.context.targets.TargetService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Proposes measurable targets a context section states (FR-CTX-06, SPEC §6.4). The user confirms,
 * edits or rejects each one; only confirmed targets are used.
 */
@Component
class ProposeTargetsTool implements CoachTool {

    private final TargetService targets;
    private final JsonMapper json;

    ProposeTargetsTool(TargetService targets, JsonMapper json) {
        this.targets = targets;
        this.json = json;
    }

    @Override
    public String name() {
        return "propose_targets";
    }

    @Override
    public String description() {
        return "Propose measurable targets that one of the user's context sections states with a number, such as"
                + " \"protein at least 180 g a day\", when the section has a target it isn't tracked against yet."
                + " Never invent numbers. The user confirms, edits or rejects each one; mention it briefly.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type",
                "object",
                "properties",
                Map.of(
                        "sectionType",
                        Map.of("type", "string", "description", "The section's type, such as nutrition"),
                        "targets",
                        Map.of(
                                "type",
                                "array",
                                "description",
                                "At most " + TargetProposal.MAX_PER_ANSWER + " targets",
                                "items",
                                TargetProposal.SCHEMA)),
                "required",
                List.of("sectionType", "targets"));
    }

    @Override
    public ToolResult call(ToolCall call) {
        JsonNode input = call.input();
        JsonNode type = input == null ? null : input.get("sectionType");
        if (type == null || !type.isString()) {
            return error("sectionType must be a section's type.");
        }
        int added;
        try {
            added = targets.proposeFromCoach(call.userId(), type.stringValue(), input.get("targets"));
        } catch (IllegalArgumentException e) {
            return error(e.getMessage());
        } catch (ErrorResponseException e) {
            String detail = e.getBody().getDetail();
            return error(detail == null ? "The targets couldn't be proposed." : detail);
        }
        return ToolResult.ok(json.createObjectNode()
                .put("proposed", added)
                .put(
                        "note",
                        added == 0
                                ? "None were new: the section already has these, or they didn't hold together."
                                : "The user will see them as targets to confirm."));
    }

    private ToolResult error(String message) {
        return ToolResult.error(json.createObjectNode().put("error", message));
    }
}
