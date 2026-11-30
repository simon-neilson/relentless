package app.relentless.ai;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.bool;
import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.oneOf;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.common.web.Problems;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;

/** The interaction tools every conversational task has (§6.4): ask, navigate, hand off, escalate. */
@Configuration
class InteractionTools {

    /** The input types a question can use (FR-INT-02). */
    static final List<String> QUESTION_TYPES = List.of(
            "single_choice",
            "multiple_choice",
            "number",
            "range",
            "date",
            "date_range",
            "yes_no",
            "short_text",
            "long_text");

    /** The screens the app can open (FR-NLI-02). */
    static final List<String> SCREENS = List.of(
            "today",
            "day",
            "log",
            "train",
            "trends",
            "chart",
            "coach",
            "history",
            "drafts",
            "library",
            "exercise_history",
            "measurement_types",
            "settings",
            "your_coach",
            "usage");

    /** The tasks the assistant can hand work to (FR-AI-03). */
    static final List<String> HANDOFF_TASKS = List.of("ask", "backfill");

    private static final Set<String> CONVERSATIONAL = Set.of("assistant", "photo", "backfill", "import_map");

    @Bean
    AiTool askUserTool() {
        return new PausingTool() {
            @Override
            public String name() {
                return "ask_user";
            }

            @Override
            public String description() {
                return "Ask the person one quick question, shown with native controls, and wait for the answer."
                        + " Use it when a detail would change the result materially or a reference is ambiguous,"
                        + " not for details that barely matter. Offer options for choices.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return object(
                        properties(
                                prop("type", oneOf("The control to show", QUESTION_TYPES)),
                                prop("prompt", string("The question, short")),
                                prop(
                                        "options",
                                        array(
                                                "For choices: the quick answers",
                                                object(
                                                        properties(
                                                                prop("value", string("What comes back")),
                                                                prop("label", string("What the person sees"))),
                                                        List.of("value", "label")))),
                                prop("unit", nullableString("For a number or range, its unit")),
                                prop("min", nullableNumber("For a number or range, the lowest value")),
                                prop("max", nullableNumber("For a number or range, the highest value")),
                                prop("allowSkip", bool("Whether the person can skip it")),
                                prop("why", string("Why you're asking, in a few words"))),
                        List.of("type", "prompt", "options", "unit", "min", "max", "allowSkip", "why"));
            }

            @Override
            public Set<String> tasks() {
                return CONVERSATIONAL;
            }

            @Override
            public ToolResult run(ToolCall call) {
                JsonNode in = call.input();
                String type = in.path("type").asString("");
                if (!QUESTION_TYPES.contains(type)) {
                    throw Problems.badRequest("type must be one of " + QUESTION_TYPES + ".");
                }
                List<AgentEvent.Option> options = new ArrayList<>();
                in.path("options")
                        .valueStream()
                        .limit(12)
                        .forEach(o -> options.add(new AgentEvent.Option(
                                o.path("value").asString(""), o.path("label").asString(""))));
                if ((type.endsWith("choice")) && options.isEmpty()) {
                    throw Problems.badRequest("A choice needs options.");
                }
                return ToolResult.pause(new AgentEvent.Question(
                        call.toolUseId(),
                        type,
                        clip(in.path("prompt").asString(""), 300),
                        options,
                        nullable(in, "unit"),
                        decimal(in, "min"),
                        decimal(in, "max"),
                        in.path("allowSkip").asBoolean(true),
                        nullable(in, "why"),
                        null));
            }
        };
    }

    @Bean
    AiTool navigateTool() {
        return new AiTool() {
            @Override
            public String name() {
                return "navigate";
            }

            @Override
            public String description() {
                return "Open a screen in the app, such as a chart for a period or an exercise's history."
                        + " Params are strings, for example {\"date\": \"2026-11-20\"} or {\"metric\": \"waist\","
                        + " \"from\": \"2026-03-01\"}.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return object(
                        properties(
                                prop("screen", oneOf("The screen", SCREENS)),
                                prop(
                                        "params",
                                        array(
                                                "Screen parameters",
                                                object(
                                                        properties(
                                                                prop("name", string("Parameter name")),
                                                                prop("value", string("Parameter value"))),
                                                        List.of("name", "value"))))),
                        List.of("screen", "params"));
            }

            @Override
            public Set<String> tasks() {
                return Set.of("assistant");
            }

            @Override
            public ToolResult run(ToolCall call) {
                String screen = call.input().path("screen").asString("");
                if (!SCREENS.contains(screen)) {
                    throw Problems.badRequest("screen must be one of " + SCREENS + ".");
                }
                Map<String, String> params = new LinkedHashMap<>();
                call.input()
                        .path("params")
                        .valueStream()
                        .limit(10)
                        .forEach(p -> params.put(
                                clip(p.path("name").asString(""), 40),
                                clip(p.path("value").asString(""), 100)));
                return ToolResult.ok(
                        "The app is opening it.", AgentEvent.navigate(new AgentEvent.Navigation(screen, params)));
            }
        };
    }

    @Bean
    AiTool handoffTool() {
        return new AiTool() {
            @Override
            public String name() {
                return "handoff";
            }

            @Override
            public String description() {
                return "Hand the person's request to the task that handles it: 'ask' for a real question about"
                        + " their data or progress, 'backfill' for filling in a past period from memory. Pass their"
                        + " request in their own words. Then reply in one line that you're passing it on; for 'ask',"
                        + " the app offers a button that asks the coach (FR-NLI-10).";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return object(
                        properties(
                                prop("task", oneOf("Where it goes", HANDOFF_TASKS)),
                                prop("input", string("The request, in the person's words"))),
                        List.of("task", "input"));
            }

            @Override
            public Set<String> tasks() {
                return Set.of("assistant");
            }

            @Override
            public ToolResult run(ToolCall call) {
                String task = call.input().path("task").asString("");
                if (!HANDOFF_TASKS.contains(task)) {
                    throw Problems.badRequest("task must be one of " + HANDOFF_TASKS + ".");
                }
                return ToolResult.ok(
                        "Handed off; the app opens it.",
                        AgentEvent.handoff(new AgentEvent.Handoff(
                                task, clip(call.input().path("input").asString(""), 4000))));
            }
        };
    }

    @Bean
    AiTool escalateTool() {
        return new AiTool() {
            @Override
            public String name() {
                return "escalate";
            }

            @Override
            public String description() {
                return "Say you aren't confident you can handle this request well. The rest of the turn moves to a"
                        + " stronger model, which continues from here.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return object(properties(prop("reason", string("Why, in a few words"))), List.of("reason"));
            }

            @Override
            public Set<String> tasks() {
                return CONVERSATIONAL;
            }

            @Override
            public ToolResult run(ToolCall call) {
                return ToolResult.escalation("A stronger model continues from here.");
            }
        };
    }

    private static String nullable(JsonNode in, String field) {
        JsonNode v = in.path(field);
        return v.isString() && !v.asString().isBlank() ? clip(v.asString(), 200) : null;
    }

    private static BigDecimal decimal(JsonNode in, String field) {
        JsonNode v = in.path(field);
        return v.isNumber() ? v.decimalValue() : null;
    }

    static String clip(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
    }
}
