package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.bool;
import static app.relentless.ai.ToolSchemas.nullableInteger;
import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.number;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.oneOf;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;
import static app.relentless.assistant.AssistantTools.ASSISTANT;
import static app.relentless.assistant.AssistantTools.LOGGERS;
import static app.relentless.assistant.Inputs.or;
import static app.relentless.assistant.Inputs.required;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AiTool;
import app.relentless.ai.ToolResult;
import app.relentless.assistant.AssistantTools.Tool;
import app.relentless.common.web.Problems;
import app.relentless.library.FoodBasis;
import app.relentless.library.LibraryApi;
import app.relentless.library.LibraryService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.OverrideMetric;
import app.relentless.logging.OverrideMode;
import app.relentless.logging.OverrideService;
import app.relentless.logging.OverridesApi;
import app.relentless.logging.Provenance;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * The assistant's tools for logging activities and measurements, overriding device data and saving
 * foods to the library (SPEC §6.4, FR-NLI-02). Every write goes through the services the app's forms
 * use, with the tool call's idempotency key (§6.6).
 */
@Configuration
class LoggingTools {

    private final EntryService entries;
    private final SessionRegistryService sessionTypes;
    private final LibraryService library;
    private final OverrideService overrides;
    private final ToolReplies replies;
    private final JsonMapper json;

    LoggingTools(
            EntryService entries,
            SessionRegistryService sessionTypes,
            LibraryService library,
            OverrideService overrides,
            ToolReplies replies,
            JsonMapper json) {
        this.entries = entries;
        this.sessionTypes = sessionTypes;
        this.library = library;
        this.overrides = overrides;
        this.replies = replies;
        this.json = json;
    }

    @Bean
    AiTool logActivityTool() {
        Map<String, Object> item = object(
                properties(
                        prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                        prop("time", nullableString("Local start time HH:MM, if known")),
                        prop("type", string("A key such as steps, walk, run, gym, golf, gardening")),
                        prop(
                                "sessionType",
                                nullableString("For a session of one of their types, that type's key from"
                                        + " get_session_types; null otherwise")),
                        prop("description", string("What it was")),
                        prop("durationMin", nullableNumber("Minutes")),
                        prop("steps", nullableInteger("Steps, if counted")),
                        prop("distanceKm", nullableNumber("Distance in km")),
                        prop(
                                "activeKcal",
                                nullableNumber("Estimated active calories; null when activityItemId is set")),
                        prop("confidence", nullableNumber("0 to 1")),
                        prop("assumptions", array("What you assumed", string("An assumption"))),
                        prop("activityItemId", nullableString("A library activity to log with its typical burn"))),
                List.of(
                        "date",
                        "time",
                        "type",
                        "sessionType",
                        "description",
                        "durationMin",
                        "steps",
                        "distanceKm",
                        "activeKcal",
                        "confidence",
                        "assumptions",
                        "activityItemId"));
        return new Tool(
                "log_activity",
                "Log activities: steps, gym sessions, sport, physical work. Estimate the active calories using the"
                        + " person's context, or pass a library activityItemId and the app uses its typical burn.",
                object(properties(prop("items", array("The activities", item))), List.of("items")),
                ASSISTANT,
                call -> {
                    List<EntryInput> inputs = new ArrayList<>();
                    int reused = 0;
                    for (JsonNode item2 : Inputs.items(call.input(), "items", 20)) {
                        LocalDate day = or(Inputs.date(item2, "date"), call.day());
                        UUID libraryId = Inputs.id(item2, "activityItemId");
                        if (libraryId != null) {
                            inputs.add(library.activityEntry(
                                    call.userId(),
                                    libraryId,
                                    Inputs.number(item2, "durationMin"),
                                    day,
                                    Inputs.time(item2, "time")));
                            reused++;
                            continue;
                        }
                        inputs.add(new EntryInput(
                                EntryKind.ACTIVITY,
                                day,
                                Inputs.time(item2, "time"),
                                Inputs.requiredText(item2, "description"),
                                null,
                                Inputs.number(item2, "confidence"),
                                Inputs.strings(item2, "assumptions"),
                                null,
                                new EntriesApi.ActivityFields(
                                        Inputs.requiredText(item2, "type").toLowerCase(Locale.ROOT),
                                        Inputs.number(item2, "durationMin"),
                                        Inputs.integer(item2, "steps"),
                                        Inputs.number(item2, "distanceKm"),
                                        Inputs.number(item2, "activeKcal"),
                                        null,
                                        sessionType(call.userId(), Inputs.text(item2, "sessionType"))),
                                null));
                    }
                    return replies.logged(
                                    call, entries.logBound(call.userId(), inputs, replies.meta(call)), "entries_logged")
                            .withEstimatesReused(reused);
                });
    }

    @Bean
    AiTool logMeasurementsTool() {
        Map<String, Object> item = object(
                properties(
                        prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                        prop("time", nullableString("Local time HH:MM, if known")),
                        prop("typeKey", string("A measurement type key from get_measurement_types")),
                        prop("value", nullableNumber("The value, or the first of a pair (systolic)")),
                        prop("value2", nullableNumber("The second of a pair (diastolic)")),
                        prop("text", nullableString("For text types")),
                        prop("unit", nullableString("The unit the person gave, such as lb or in; the app converts")),
                        prop("note", nullableString("Anything worth noting about the reading"))),
                List.of("date", "time", "typeKey", "value", "value2", "text", "unit", "note"));
        return new Tool(
                "log_measurements",
                "Log measurements exactly as the person gave them. Never estimate or invent a measurement.",
                object(properties(prop("items", array("The measurements", item))), List.of("items")),
                ASSISTANT,
                call -> {
                    List<EntryInput> inputs = new ArrayList<>();
                    for (JsonNode m : Inputs.items(call.input(), "items", 20)) {
                        inputs.add(new EntryInput(
                                EntryKind.MEASUREMENT,
                                or(Inputs.date(m, "date"), call.day()),
                                Inputs.time(m, "time"),
                                null,
                                null,
                                null,
                                null,
                                null,
                                null,
                                new EntriesApi.MeasurementFields(
                                        Inputs.requiredText(m, "typeKey"),
                                        Inputs.number(m, "value"),
                                        Inputs.number(m, "value2"),
                                        Inputs.text(m, "text"),
                                        Inputs.text(m, "unit"),
                                        Inputs.text(m, "note"))));
                    }
                    return replies.logged(
                            call, entries.logBound(call.userId(), inputs, replies.meta(call)), "entries_logged");
                });
    }

    @Bean
    AiTool setOverrideTool() {
        return new Tool(
                "set_override",
                "Override device data: add steps the watch missed, replace a wrong total, or exclude a bad reading."
                        + " Always give the reason.",
                object(
                        properties(
                                prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                                prop(
                                        "metric",
                                        oneOf("What it overrides", List.of("steps", "active_kcal", "measurement"))),
                                prop("mode", oneOf("How", List.of("replace", "add", "exclude"))),
                                prop("value", nullableNumber("The replacement or the amount to add; null to exclude")),
                                prop("reason", string("Why, in the person's words")),
                                prop("targetEntryId", nullableString("For excluding one reading, its entry id"))),
                        List.of("date", "metric", "mode", "value", "reason", "targetEntryId")),
                ASSISTANT,
                call -> {
                    JsonNode in = call.input();
                    OverridesApi.OverrideResult result = overrides.setBound(
                            call.userId(),
                            new OverridesApi.OverrideRequest(
                                    or(Inputs.date(in, "date"), call.day()),
                                    required(Inputs.enumValue(in, "metric", OverrideMetric.class)),
                                    required(Inputs.enumValue(in, "mode", OverrideMode.class)),
                                    Inputs.number(in, "value"),
                                    Inputs.requiredText(in, "reason"),
                                    Inputs.id(in, "targetEntryId")),
                            replies.meta(call));
                    ObjectNode out = json.createObjectNode();
                    out.put("changesetId", result.changesetId().toString());
                    out.put("message", "Saved. The effective value now uses it.");
                    return ToolResult.ok(
                            out,
                            AgentEvent.applied(new AgentEvent.Applied(
                                    "override_set",
                                    result.override().reason(),
                                    result.changesetId(),
                                    json.valueToTree(result.override()))));
                });
    }

    @Bean
    AiTool saveFoodToLibraryTool() {
        return new Tool(
                "save_food_to_library",
                "Save a food the person eats often to their library, with nutrition per 100 g, per 100 ml, per"
                        + " piece or per serving, so it scales next time without estimating.",
                object(
                        properties(
                                prop("name", string("Its name")),
                                prop("aliases", array("Other names for it", string("A name"))),
                                prop(
                                        "basis",
                                        oneOf(
                                                "What the numbers are per",
                                                List.of("per_100g", "per_100ml", "per_piece", "per_serving"))),
                                prop(
                                        "servingNote",
                                        nullableString(
                                                "What one piece or serving is, or what a usual serve is called")),
                                prop(
                                        "serveSize",
                                        nullableNumber("For a food per 100 g or per 100 ml, its usual serve in g or ml,"
                                                + " where one is known (a cup of coffee, a slice of bread)")),
                                prop("kcal", number("Energy per basis")),
                                prop("proteinG", nullableNumber("Protein per basis")),
                                prop("carbsG", nullableNumber("Carbs per basis")),
                                prop("fatG", nullableNumber("Fat per basis")),
                                prop("sugarG", nullableNumber("Sugar per basis")),
                                prop("fibreG", nullableNumber("Fibre per basis")),
                                prop("alcoholStd", nullableNumber("Standard drinks per basis")),
                                prop("fromLabel", bool("The numbers are from a label, so they're precise"))),
                        List.of(
                                "name",
                                "aliases",
                                "basis",
                                "servingNote",
                                "serveSize",
                                "kcal",
                                "proteinG",
                                "carbsG",
                                "fatG",
                                "sugarG",
                                "fibreG",
                                "alcoholStd",
                                "fromLabel")),
                LOGGERS,
                call -> {
                    JsonNode in = call.input();
                    LibraryApi.FoodItemView saved = library.saveFoodBound(
                            call.userId(),
                            new LibraryApi.FoodItemInput(
                                    Inputs.requiredText(in, "name"),
                                    Inputs.strings(in, "aliases"),
                                    required(Inputs.enumValue(in, "basis", FoodBasis.class)),
                                    Inputs.text(in, "servingNote"),
                                    Inputs.number(in, "serveSize"),
                                    required(Inputs.number(in, "kcal")),
                                    Inputs.number(in, "proteinG"),
                                    Inputs.number(in, "carbsG"),
                                    Inputs.number(in, "fatG"),
                                    Inputs.number(in, "sugarG"),
                                    Inputs.number(in, "fibreG"),
                                    Inputs.number(in, "alcoholStd"),
                                    in.path("fromLabel").asBoolean(false) ? Provenance.PRECISE : Provenance.ESTIMATED,
                                    null));
                    ObjectNode out = json.createObjectNode();
                    out.put("foodItemId", saved.id().toString());
                    return ToolResult.ok(
                            out,
                            AgentEvent.applied(new AgentEvent.Applied(
                                    "library_saved",
                                    "Saved " + saved.name() + " to your library",
                                    null,
                                    json.valueToTree(saved))));
                });
    }

    /** The id of the person's session type with this key, or a problem Claude can fix. */
    private UUID sessionType(UUID userId, String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        sessionTypes.seed(userId);
        return sessionTypes
                .registry(userId)
                .type(key.strip())
                .filter(t -> !t.archived() && !t.category().archived() && t.id() != null)
                .map(SessionRegistry.Type::id)
                .orElseThrow(() -> Problems.of(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        "That's none of their session types' keys. Call get_session_types, or log it as plain"
                                + " activity."));
    }
}
