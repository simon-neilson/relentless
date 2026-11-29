package app.relentless.coach.proposals;

import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Proposes a change to one of the user's context sections (FR-CTX-08, SPEC §6.4). It's shown to the
 * user as a change to approve; the coach never edits context itself.
 */
// Named apart from M4's assistant tool bean of the same name (AssistantTools.proposeContextEditTool).
@Component("coachProposeContextEditTool")
class ProposeContextEditTool implements CoachTool {

    private final ProposalService proposals;
    private final JsonMapper json;

    ProposeContextEditTool(ProposalService proposals, JsonMapper json) {
        this.proposals = proposals;
        this.json = json;
    }

    @Override
    public String name() {
        return "propose_context_edit";
    }

    @Override
    public String description() {
        return "Suggest a change to one of the user's context sections when their data shows it's out of date: a phase"
                + " target reached, an event over, a rule they've clearly moved on from. Give the section's whole new"
                + " text, keeping everything that still holds, and why in a sentence. The user sees it as a change to"
                + " accept or reject; nothing changes until they do. Mention it briefly in what you write.";
    }

    @Override
    public Map<String, Object> inputSchema() {
        return Map.of(
                "type", "object",
                "properties",
                        Map.of(
                                "sectionType",
                                        Map.of(
                                                "type",
                                                "string",
                                                "description",
                                                "The section's type, such as goals_phases"),
                                "newBodyMd", Map.of("type", "string", "description", "The section's whole new text"),
                                "reason", Map.of("type", "string", "description", "Why, in a sentence")),
                "required", List.of("sectionType", "newBodyMd", "reason"));
    }

    @Override
    public ToolResult call(ToolCall call) {
        JsonNode input = call.input();
        ProposalService.Result result = proposals.propose(
                call.userId(),
                text(input, "sectionType"),
                text(input, "newBodyMd"),
                text(input, "reason"),
                call.outputId());
        if (result.problem() != null) {
            return ToolResult.error(json.createObjectNode().put("error", result.problem()));
        }
        call.notes().addProposal(result.id());
        return ToolResult.ok(json.createObjectNode()
                .put("proposed", true)
                .put("note", "The user will see it as a change to accept or reject."));
    }

    private static String text(JsonNode input, String key) {
        JsonNode node = input == null ? null : input.get(key);
        return node != null && node.isString() ? node.stringValue() : null;
    }
}
