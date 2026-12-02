package app.relentless.coach.proposals;

import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.coach.tools.CoachTool;
import app.relentless.coach.tools.ToolCall;
import app.relentless.coach.tools.ToolResult;
import app.relentless.sessions.SessionProposals;
import app.relentless.sessions.SessionTools;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The coach's session tools (FR-TRN-39): the person's types, proposing a category or a type, and
 * logging a session they say they did. Proposals are saved only on the person's yes, as context
 * edits and targets are.
 */
@Configuration
class SessionCoachTools {

    private final SessionTools tools;
    private final JsonMapper json;

    SessionCoachTools(SessionTools tools, JsonMapper json) {
        this.tools = tools;
        this.json = json;
    }

    @Bean
    CoachTool getSessionTypesCoachTool() {
        return tool(
                "get_session_types",
                SessionTools.TYPES_DESCRIPTION,
                SessionTools.typesSchema(),
                call -> tools.types(call.userId()));
    }

    @Bean
    CoachTool proposeSessionCategoryCoachTool() {
        return tool(
                "propose_session_category",
                "Propose a new session category when the person records, or wants to record, something none of"
                        + " their categories fits, such as practice of a new skill. Nothing is saved until they"
                        + " accept it in Train; mention it in a sentence.",
                object(
                        properties(
                                prop("category", SessionTools.categorySchema()),
                                prop("reason", string("Why, in a sentence, from what they said"))),
                        List.of("category", "reason")),
                call -> tools.proposeCategory(call.userId(), call.input(), SessionProposals.Source.COACH));
    }

    @Bean
    CoachTool proposeSessionTypeCoachTool() {
        return tool(
                "propose_session_type",
                "Propose a new session type, in one of their categories (categoryKey) or a new one"
                        + " (newCategory), when they do something regularly that none of their types is. Pass a"
                        + " session only when they said they did one. Nothing is saved until they accept it in"
                        + " Train; mention it in a sentence.",
                object(
                        properties(
                                prop("categoryKey", nullableString("One of their categories' keys, or null")),
                                prop(
                                        "newCategory",
                                        Map.of(
                                                "anyOf",
                                                List.of(SessionTools.categorySchema(), Map.of("type", "null")))),
                                prop("type", SessionTools.typeSchema()),
                                prop("session", SessionTools.sessionSchema("A session they said they did, or null")),
                                prop("reason", string("Why, in a sentence, from what they said"))),
                        List.of("categoryKey", "newCategory", "type", "session", "reason")),
                call -> tools.proposeType(call.userId(), call.input(), SessionProposals.Source.COACH));
    }

    @Bean
    CoachTool logSessionCoachTool() {
        return tool(
                "log_session",
                "Log a session of one of their types that they tell you they did. Never one that's planned,"
                        + " skipped or missed, and never a guess: nothing creates a session that wasn't done.",
                object(
                        properties(
                                prop("typeKey", string("The key of one of their session types")),
                                prop("session", SessionTools.sessionSchema("The session they did")),
                                prop("description", nullableString("What they did, in their words, briefly")),
                                prop(
                                        "activeKcal",
                                        nullableNumber("Active calories, only for a type that burns energy and"
                                                + " only when they gave it or a device measured it"))),
                        List.of("typeKey", "session", "description", "activeKcal")),
                call -> tools.logSession(call.userId(), call.input(), call.today()));
    }

    private CoachTool tool(
            String name, String description, Map<String, Object> schema, Function<ToolCall, JsonNode> run) {
        return new CoachTool() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public String description() {
                return description;
            }

            @Override
            public Map<String, Object> inputSchema() {
                return schema;
            }

            @Override
            public ToolResult call(ToolCall call) {
                try {
                    return ToolResult.ok(run.apply(call));
                } catch (ErrorResponseException e) {
                    String detail = e.getBody().getDetail();
                    return ToolResult.error(
                            json.createObjectNode().put("error", detail == null ? "That couldn't be done." : detail));
                }
            }
        };
    }
}
