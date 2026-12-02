package app.relentless.sessions;

import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The Log assistant's session tools (FR-TRN-39): its person's types, and proposing a new one. */
@Configuration
class SessionAssistantTools {

    private static final Set<String> ASSISTANT = Set.of("assistant");

    private final SessionTools tools;

    SessionAssistantTools(SessionTools tools) {
        this.tools = tools;
    }

    @Bean
    AiTool getSessionTypesAssistantTool() {
        return new Tool(
                "get_session_types",
                SessionTools.TYPES_DESCRIPTION,
                SessionTools.typesSchema(),
                call -> ToolResult.ok(tools.types(call.userId())));
    }

    @Bean
    AiTool proposeSessionTypeAssistantTool() {
        return new Tool(
                "propose_session_type",
                "When the person says they did, or want to record, a kind of session none of their types is,"
                        + " propose a type for it: in one of their categories (categoryKey), or with a new category"
                        + " (newCategory) when none fits. Pass the session they said they did, so it's logged when"
                        + " they accept. Nothing is saved until they accept it in Train: tell them so, and log"
                        + " nothing else for it.",
                object(
                        properties(
                                prop("categoryKey", nullableString("One of their categories' keys, or null")),
                                prop("newCategory", nullable(SessionTools.categorySchema())),
                                prop("type", SessionTools.typeSchema()),
                                prop(
                                        "session",
                                        SessionTools.sessionSchema(
                                                "The session they said they did, or null if they only want to track it")),
                                prop("reason", string("Why, in a sentence, from their words"))),
                        List.of("categoryKey", "newCategory", "type", "session", "reason")),
                call -> ToolResult.ok(
                        tools.proposeType(call.userId(), call.input(), SessionProposals.Source.ASSISTANT)));
    }

    static Map<String, Object> nullable(Map<String, Object> schema) {
        return Map.of("anyOf", List.of(schema, Map.of("type", "null")));
    }

    private record Tool(
            String name, String description, Map<String, Object> inputSchema, Function<ToolCall, ToolResult> runner)
            implements AiTool {

        @Override
        public Set<String> tasks() {
            return ASSISTANT;
        }

        @Override
        public ToolResult run(ToolCall call) {
            return runner.apply(call);
        }
    }
}
