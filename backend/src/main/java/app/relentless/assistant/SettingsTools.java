package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;
import static app.relentless.assistant.AssistantTools.ASSISTANT;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AiTool;
import app.relentless.ai.ToolResult;
import app.relentless.assistant.AssistantTools.Tool;
import app.relentless.coach.proposals.ProposalService;
import app.relentless.common.web.Problems;
import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import app.relentless.settings.SettingsService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The assistant's tools for settings and context, always confirmed first (FR-NLI-06): a settings
 * change waits for a tap, and a context edit is filed as a proposal to accept or reject.
 */
@Configuration
class SettingsTools {

    private final SettingsService settings;
    private final ContextService context;
    private final ProposalService proposals;
    private final JsonMapper json;

    SettingsTools(SettingsService settings, ContextService context, ProposalService proposals, JsonMapper json) {
        this.settings = settings;
        this.context = context;
        this.proposals = proposals;
        this.json = json;
    }

    @Bean
    AiTool updateSettingsTool() {
        return new Tool(
                "update_settings",
                "Change the person's settings, such as undo.seconds or day.cutoffHour. Reminders are settings too:"
                        + " reminders.<morning|evening|measurements|unlogged>.enabled and .minuteOfDay (minutes"
                        + " after midnight); a reminder of their own is add_reminder. They see the change and tap to"
                        + " confirm. Values are JSON, such as 20,"
                        + " true or \"logged\".",
                object(
                        properties(prop(
                                "changes",
                                array(
                                        "Settings to change",
                                        object(
                                                properties(
                                                        prop("key", string("Setting key")),
                                                        prop("value", string("New value as JSON"))),
                                                List.of("key", "value"))))),
                        List.of("changes")),
                ASSISTANT,
                call -> {
                    Map<String, JsonNode> changes = new LinkedHashMap<>();
                    for (JsonNode c : Inputs.items(call.input(), "changes", 10)) {
                        String raw = Inputs.requiredText(c, "value");
                        JsonNode value;
                        try {
                            value = json.readTree(raw);
                        } catch (RuntimeException e) {
                            value = json.getNodeFactory().stringNode(raw);
                        }
                        changes.put(Inputs.requiredText(c, "key"), value);
                    }
                    if (!call.confirmed()) {
                        return ToolResult.pause(new AgentEvent.Question(
                                call.toolUseId(),
                                "confirm",
                                "Change " + String.join(", ", changes.keySet()) + "?",
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                "Settings change",
                                json.valueToTree(changes)));
                    }
                    settings.update(call.userId(), changes);
                    return ToolResult.ok(
                            "Saved.",
                            AgentEvent.applied(new AgentEvent.Applied(
                                    "settings_changed",
                                    "Changed " + String.join(", ", changes.keySet()),
                                    null,
                                    json.valueToTree(changes))));
                });
    }

    @Bean
    AiTool proposeContextEditTool() {
        return new Tool(
                "propose_context_edit",
                "Propose adding to one of the person's context sections, such as a new medication in Health &"
                        + " medical or a trip in Events. It's filed as a suggested edit they accept or reject in Your"
                        + " coach; nothing changes until they do. Write the addition in their words.",
                object(
                        properties(
                                prop("sectionType", string("The section type, such as events or health_medical")),
                                prop("addition", string("Markdown to add to the end of the section")),
                                prop("reason", string("Why, in a few words"))),
                        List.of("sectionType", "addition", "reason")),
                ASSISTANT,
                call -> {
                    String type = Inputs.requiredText(call.input(), "sectionType");
                    String addition = Inputs.requiredText(call.input(), "addition");
                    ContextApi.Section section = context.list(call.userId()).sections().stream()
                            .filter(s -> s.type().equals(type))
                            .findFirst()
                            .orElseThrow(() -> Problems.badRequest("No section of type " + type + "."));
                    String body = section.bodyMd().isBlank()
                            ? addition
                            : section.bodyMd().stripTrailing() + "\n\n" + addition;
                    // Filed as a proposed edit (FR-CTX-08): they see it as a change to accept or reject.
                    ProposalService.Result filed = proposals.propose(
                            call.userId(), type, body, Inputs.requiredText(call.input(), "reason"), null);
                    if (filed.problem() != null) {
                        throw Problems.badRequest(filed.problem());
                    }
                    return ToolResult.ok(
                            "Suggested an addition to " + section.title()
                                    + ". They'll see it in Your coach to accept or reject; tell them so.",
                            AgentEvent.applied(new AgentEvent.Applied(
                                    "context_proposed", "Suggested an addition to " + section.title(), null, null)));
                });
    }
}
