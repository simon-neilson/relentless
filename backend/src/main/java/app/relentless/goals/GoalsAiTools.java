package app.relentless.goals;

import static app.relentless.ai.ToolSchemas.bool;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AiTool;
import app.relentless.ai.ReadOnlyTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.context.targets.TargetService;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Goals in the AI core's registry (SPEC §6.4): {@code get_goal_progress}, which the coach's
 * briefing, weekly review and reactions lead with (FR-GOAL-09), and the assistant's {@code
 * tick_habit}, so "did my stretching" in Log ticks the habit (FR-GOAL-07).
 */
@Configuration(proxyBeanMethods = false)
class GoalsAiTools {

    static final String GET_GOAL_PROGRESS = "get_goal_progress";
    static final String TICK_HABIT = "tick_habit";

    /** The tasks that log: typed or spoken input, and photos. */
    private static final Set<String> LOGGERS = Set.of("assistant", "photo");

    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("en-AU"));

    @Bean
    AiTool getGoalProgressAiTool(GoalsService goals, JsonMapper json) {
        return new ReadOnlyTool(
                GET_GOAL_PROGRESS,
                "The user's goals, in their priority order, and how each is going on a day, as Today shows them:"
                        + " the figure for the period against the target, the status (DONE, ON_TRACK, BEHIND,"
                        + " OFF_TRACK, TO_GO while the day or week is open, TOO_EARLY, NO_DATA), the pace expected"
                        + " by now, a by-date goal's start, due date and change still needed a week, an ongoing"
                        + " level's change over the last 2 weeks (recentChange: it has no date, so it's on track"
                        + " while heading toward the target), a habit's tick and streak, and the 7 periods before,"
                        + " oldest first. NO_DATA on a level such as weight means no weigh-in in the period. A long"
                        + " goal may have milestones (checkpoints every few weeks, the goal itself last): then its"
                        + " status is for the next milestone, and milestones says how many are reached, which is"
                        + " next and how far there is to go; canBreakDown says a goal is long enough to have them"
                        + " and has none. Give date (YYYY-MM-DD), or null for today.",
                object(properties(prop("date", nullableString("YYYY-MM-DD; null for today"))), List.of("date")),
                call -> json.valueToTree(goals.progressBound(call.userId(), dateOr(call, "date"))));
    }

    @Bean
    AiTool tickHabitAiTool(TargetService targets, HabitTicks ticks, JsonMapper json) {
        return new AiTool() {
            @Override
            public String name() {
                return TICK_HABIT;
            }

            @Override
            public String description() {
                return "Tick a habit goal off for a day (\"did my stretching\", \"meditated yesterday\"), or untick"
                        + " it. Give the habit's name as the person's goals have it; if the words could be two"
                        + " habits, the result lists them, so ask which.";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return object(
                        properties(
                                prop("habit", string("The habit goal's name, or words for it")),
                                prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                                prop("done", bool("true to tick, false to untick"))),
                        List.of("habit", "date", "done"));
            }

            @Override
            public Set<String> tasks() {
                return LOGGERS;
            }

            @Override
            public ToolResult run(ToolCall call) {
                LocalDate date;
                try {
                    date = dateOr(call, "date");
                } catch (IllegalArgumentException e) {
                    return ToolResult.error(e.getMessage());
                }
                if (date.isAfter(call.day())) {
                    return ToolResult.error("A habit can't be ticked for a day that hasn't come yet.");
                }
                JsonNode words = call.input().get("habit");
                String asked = words == null || words.isNull()
                        ? ""
                        : words.asString("").trim();
                List<TargetService.Goal> habits = targets.goalsBound(call.userId(), date).stream()
                        .filter(g -> TargetService.isHabit(g.target().metric()))
                        .toList();
                if (habits.isEmpty()) {
                    return ToolResult.error("The person has no habit goals. Offer to set one up with their coach.");
                }
                List<TargetService.Goal> matches = HabitMatch.find(asked, habits);
                if (matches.size() != 1) {
                    List<String> names =
                            habits.stream().map(g -> g.target().name()).toList();
                    return ToolResult.error((matches.isEmpty()
                                    ? "No habit matches \"" + asked + "\". "
                                    : "\"" + asked + "\" could be more than one habit. ")
                            + "Their habits: " + String.join(", ", names) + ". Ask which one.");
                }
                TargetService.Goal habit = matches.getFirst();
                UUID id = habit.target().id();
                JsonNode doneNode = call.input().get("done");
                boolean done = doneNode == null || doneNode.isNull() || doneNode.asBoolean(true);
                if (done) {
                    ticks.tick(call.userId(), id, date);
                } else {
                    ticks.untick(call.userId(), id, date);
                }
                String name = habit.target().name();
                String when = date.equals(call.day()) ? "today" : DAY.format(date);
                String summary = (done ? "Ticked " : "Unticked ") + name + " for " + when;
                ObjectNode out = json.createObjectNode();
                out.put("habit", name);
                out.put("date", date.toString());
                out.put("ticked", done);
                out.put("message", summary + ".");
                ObjectNode detail = json.createObjectNode();
                detail.put("goalId", id.toString());
                detail.put("date", date.toString());
                detail.put("ticked", done);
                return ToolResult.ok(
                        out,
                        AgentEvent.applied(new AgentEvent.Applied(
                                done ? "habit_ticked" : "habit_unticked", summary, null, detail)));
            }
        };
    }

    private static LocalDate dateOr(ToolCall call, String field) {
        JsonNode value = call.input().get(field);
        if (value == null || value.isNull() || value.asString("").isBlank()) {
            return call.day();
        }
        try {
            return LocalDate.parse(value.asString());
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException(field + " must be YYYY-MM-DD.", e);
        }
    }
}
