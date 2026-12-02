package app.relentless.reminders;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.nullableOneOf;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.oneOf;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.context.targets.TargetService;
import app.relentless.goals.HabitMatch;
import app.relentless.reminders.RemindersApi.CustomReminder;
import app.relentless.reminders.RemindersApi.CustomReminderRequest;
import app.relentless.reminders.RemindersApi.ReminderTie;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reminders in the AI core's registry: the assistant's {@code add_reminder}, so "remind me to do my
 * eye exercises at 6 on weekdays" makes one, after a tap to confirm (FR-NOT-03, FR-NLI-06).
 */
@Configuration(proxyBeanMethods = false)
class RemindersAiTools {

    static final String ADD_REMINDER = "add_reminder";

    private static final List<String> DAYS =
            List.of("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY");

    private static final DateTimeFormatter CLOCK =
            DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("en-AU"));

    @Bean
    AiTool addReminderAiTool(RemindersService reminders, TargetService targets, JsonMapper json) {
        return new AiTool() {
            @Override
            public String name() {
                return ADD_REMINDER;
            }

            @Override
            public String description() {
                return "Add a reminder of the person's own (\"remind me to do my eye exercises at 6 on weekdays\"): a"
                        + " short name, the days of the week and a time. Tie it to a habit goal, a goal or a session"
                        + " of their training block when the words name one, so tapping it opens that; the result"
                        + " lists the choices if the name doesn't match. They see it and tap to confirm. The built-in"
                        + " morning, evening, measurement and unlogged-day reminders are settings instead"
                        + " (update_settings).";
            }

            @Override
            public Map<String, Object> inputSchema() {
                return object(
                        properties(
                                prop("name", string("What the reminder says, short, such as \"Eye exercises\"")),
                                prop("days", array("The days it comes; all seven for every day", oneOf("Day", DAYS))),
                                prop("time", string("When, on the 24-hour clock: HH:MM, such as 18:00")),
                                prop(
                                        "tie",
                                        nullableOneOf(
                                                "What tapping it opens: a habit to tick, a goal, or a session to"
                                                        + " start; null for Today",
                                                List.of("habit", "goal", "session"))),
                                prop(
                                        "tieName",
                                        nullableString("The habit's, goal's or session's name; null with no tie"))),
                        List.of("name", "days", "time", "tie", "tieName"));
            }

            @Override
            public Set<String> tasks() {
                return Set.of("assistant");
            }

            @Override
            public ToolResult run(ToolCall call) {
                JsonNode in = call.input();
                String name = in.path("name").asString("").strip();
                if (name.isEmpty() || name.length() > 60) {
                    return ToolResult.error("Give the reminder a name of 1 to 60 characters.");
                }
                Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
                for (JsonNode day : in.path("days")) {
                    try {
                        days.add(DayOfWeek.valueOf(day.asString("").toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException e) {
                        return ToolResult.error("Days are MONDAY to SUNDAY.");
                    }
                }
                if (days.isEmpty()) {
                    return ToolResult.error("Give at least one day.");
                }
                LocalTime time;
                try {
                    time = LocalTime.parse(in.path("time").asString(""));
                } catch (DateTimeParseException e) {
                    return ToolResult.error("time must be HH:MM on the 24-hour clock.");
                }
                ReminderTie tie = null;
                UUID tieId = null;
                String tieName = null;
                String tieKind = in.path("tie").isNull() ? "" : in.path("tie").asString("");
                if (!tieKind.isBlank()) {
                    String words = in.path("tieName").isNull()
                            ? ""
                            : in.path("tieName").asString("");
                    Tie found = tie(call, tieKind, words, reminders, targets);
                    if (found.error() != null) {
                        return ToolResult.error(found.error());
                    }
                    tie = found.tie();
                    tieId = found.id();
                    tieName = found.name();
                }
                String when = when(days) + " at " + CLOCK.format(time).toLowerCase(Locale.ROOT);
                String summary = name + ", " + when + (tieName == null ? "" : ", opening " + tieName);
                ObjectNode preview = json.createObjectNode();
                preview.put("name", name);
                preview.put("when", when);
                preview.put("opens", tieName == null ? "Today" : tieName);
                if (!call.confirmed()) {
                    return ToolResult.pause(new AgentEvent.Question(
                            call.toolUseId(),
                            "confirm",
                            "Add a reminder: " + summary + "?",
                            List.of(),
                            null,
                            null,
                            null,
                            false,
                            "Reminder",
                            preview));
                }
                CustomReminder saved;
                try {
                    saved = reminders.createBound(
                            call.userId(),
                            new CustomReminderRequest(
                                    null, name, List.copyOf(days), time.getHour() * 60 + time.getMinute(), tie, tieId),
                            call.day());
                } catch (ErrorResponseException e) {
                    return ToolResult.error(e.getBody().getDetail());
                }
                ObjectNode detail = json.createObjectNode();
                detail.put("reminderId", saved.id().toString());
                return ToolResult.ok(
                        "Added.",
                        AgentEvent.applied(new AgentEvent.Applied(
                                "reminder_added", "Added a reminder: " + summary, null, detail)));
            }
        };
    }

    private record Tie(ReminderTie tie, UUID id, String name, String error) {}

    private static Tie tie(
            ToolCall call, String kind, String words, RemindersService reminders, TargetService targets) {
        if (kind.equals("session")) {
            List<RemindersService.Session> sessions = reminders.activeSessions(call.userId());
            List<RemindersService.Session> matches = sessions.stream()
                    .filter(s -> s.name().equalsIgnoreCase(words.strip()))
                    .toList();
            if (matches.isEmpty()) {
                matches = sessions.stream()
                        .filter(s -> s.name()
                                        .toLowerCase(Locale.ROOT)
                                        .contains(words.strip().toLowerCase(Locale.ROOT))
                                && !words.isBlank())
                        .toList();
            }
            if (matches.size() != 1) {
                return new Tie(
                        null,
                        null,
                        null,
                        sessions.isEmpty()
                                ? "There's no active training block, so no session to tie it to. Leave the tie null."
                                : "Which session? The block's sessions: "
                                        + String.join(
                                                ", ",
                                                sessions.stream()
                                                        .map(RemindersService.Session::name)
                                                        .toList())
                                        + ".");
            }
            return new Tie(
                    ReminderTie.SESSION,
                    matches.getFirst().id(),
                    matches.getFirst().name(),
                    null);
        }
        boolean habit = kind.equals("habit");
        List<TargetService.Goal> goals = targets.goalsBound(call.userId(), call.day()).stream()
                .filter(g -> !habit || TargetService.isHabit(g.target().metric()))
                .toList();
        List<TargetService.Goal> matches = HabitMatch.find(words, goals);
        if (matches.size() != 1) {
            List<String> names =
                    new ArrayList<>(goals.stream().map(g -> g.target().name()).toList());
            return new Tie(
                    null,
                    null,
                    null,
                    names.isEmpty()
                            ? "The person has no " + (habit ? "habit goals" : "goals")
                                    + " to tie it to. Leave the tie null."
                            : "Which " + (habit ? "habit" : "goal") + "? Theirs: " + String.join(", ", names) + ".");
        }
        TargetService.Goal goal = matches.getFirst();
        return new Tie(
                habit || TargetService.isHabit(goal.target().metric()) ? ReminderTie.HABIT : ReminderTie.GOAL,
                goal.target().id(),
                goal.target().name(),
                null);
    }

    /** "every day", "weekdays", "weekends" or "Mon, Wed and Fri". */
    static String when(Set<DayOfWeek> days) {
        if (days.size() == 7) {
            return "every day";
        }
        if (days.equals(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))) {
            return "weekdays";
        }
        if (days.equals(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
            return "weekends";
        }
        List<String> names = days.stream()
                .sorted()
                .map(d -> d.getDisplayName(TextStyle.SHORT, Locale.ENGLISH))
                .toList();
        if (names.size() == 1) {
            return days.iterator().next().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + "s";
        }
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.getLast();
    }
}
