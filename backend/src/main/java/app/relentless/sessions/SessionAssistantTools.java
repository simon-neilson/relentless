package app.relentless.sessions;

import static app.relentless.ai.ToolSchemas.array;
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

    /** A page arrives typed or pasted (the assistant) or as a screenshot (the photo task). */
    private static final Set<String> PAGE_READERS = Set.of("assistant", "photo");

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
                PAGE_READERS,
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

    @Bean
    AiTool proposeSessionsFromPageTool() {
        return new Tool(
                "propose_sessions_from_page",
                "When the person shares a progress or activity page (a screenshot or pasted text) from"
                        + " somewhere they do one of their session types, propose what it shows. A session only"
                        + " where the page gives the day and how long. A figure that isn't a session, such as a"
                        + " count of things mastered or completed, as one of the type's totals on the day the page"
                        + " was read: use a total of theirs that is RECORDED, or give a new one a name and unit."
                        + " A streak, a goal or a schedule is neither; leave it out. Never make a session from a"
                        + " figure. Nothing is saved until they accept it in Train: tell them so.",
                object(
                        properties(
                                prop("typeKey", string("The key of their session type these are")),
                                prop(
                                        "sessions",
                                        array(
                                                "Each session the page shows; empty if it shows none",
                                                SessionTools.sessionObjectSchema())),
                                prop(
                                        "totals",
                                        array(
                                                "Each figure the page shows that isn't a session; empty if none",
                                                SessionTools.totalObjectSchema())),
                                prop("reason", string("What page it was, in a sentence"))),
                        List.of("typeKey", "sessions", "totals", "reason")),
                PAGE_READERS,
                call -> ToolResult.ok(
                        tools.proposePage(call.userId(), call.input(), SessionProposals.Source.ASSISTANT, call.day())));
    }

    static Map<String, Object> nullable(Map<String, Object> schema) {
        return Map.of("anyOf", List.of(schema, Map.of("type", "null")));
    }

    private record Tool(
            String name,
            String description,
            Map<String, Object> inputSchema,
            Set<String> tasks,
            Function<ToolCall, ToolResult> runner)
            implements AiTool {

        Tool(String name, String description, Map<String, Object> inputSchema, Function<ToolCall, ToolResult> runner) {
            this(name, description, inputSchema, ASSISTANT, runner);
        }

        @Override
        public ToolResult run(ToolCall call) {
            return runner.apply(call);
        }
    }
}
