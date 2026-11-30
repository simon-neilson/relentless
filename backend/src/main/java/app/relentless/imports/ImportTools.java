package app.relentless.imports;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableOneOf;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.number;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.oneOf;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.common.web.Problems;
import app.relentless.imports.ImportsApi.ActivityColumn;
import app.relentless.imports.ImportsApi.ImportMapping;
import app.relentless.imports.ImportsApi.MeasurementColumn;
import app.relentless.logging.EntriesApi.ActivityFields;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntriesApi.FoodFields;
import app.relentless.logging.EntryKind;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * The import_map task's tools (SPEC §6.4, FR-BACK-06): one stores a proposed mapping on the
 * import, the other adds itemised entries to the import's draft. Each finds its import by the
 * conversation, and writes only through {@link ImportService}, so Claude never writes entries
 * directly: everything goes to a draft for the person to review.
 */
@Configuration
class ImportTools {

    static final Set<String> IMPORT_MAP = Set.of(ImportService.TASK);
    private static final int MAX_ITEMS = 200;
    private static final List<String> SLOTS = List.of("breakfast", "lunch", "dinner", "snack", "drink");

    private final ImportService imports;

    ImportTools(ImportService imports) {
        this.imports = imports;
    }

    record Tool(
            String name,
            String description,
            Map<String, Object> inputSchema,
            Set<String> tasks,
            Function<ToolCall, ToolResult> runner)
            implements AiTool {

        @Override
        public ToolResult run(ToolCall call) {
            return runner.apply(call);
        }
    }

    @Bean
    AiTool proposeImportMappingTool() {
        Map<String, Object> column = nullableString("The column's header exactly as given, or null if there's none");
        return new Tool(
                "propose_import_mapping",
                "Store your proposed mapping of the uploaded file's columns onto entries. Name columns by their"
                        + " headers exactly as given. The person checks it before anything is imported.",
                object(
                        properties(
                                prop("sheet", nullableString("The sheet to import; null for the selected one")),
                                prop("dateColumn", string("The column holding each row's date")),
                                prop(
                                        "dateFormat",
                                        nullableString("The dates' format as a pattern such as d/M/yyyy or"
                                                + " yyyy-MM-dd; null to read them day-first")),
                                prop("kcal", column),
                                prop("proteinG", column),
                                prop("carbsG", column),
                                prop("fatG", column),
                                prop("sugarG", column),
                                prop("fibreG", column),
                                prop("alcohol", column),
                                prop(
                                        "alcoholAs",
                                        nullableOneOf(
                                                "Whether the alcohol column is a mark or a number of standard drinks",
                                                List.of("mark", "std_drinks"))),
                                prop("notes", column),
                                prop(
                                        "measurements",
                                        array(
                                                "Columns holding measurements",
                                                object(
                                                        properties(
                                                                prop("column", string("The column's header")),
                                                                prop("typeKey", string("A measurement type key")),
                                                                prop(
                                                                        "unit",
                                                                        nullableString("The column's unit if it isn't"
                                                                                + " the type's own"))),
                                                        List.of("column", "typeKey", "unit")))),
                                prop(
                                        "activities",
                                        array(
                                                "Columns whose mark means an activity happened that day",
                                                object(
                                                        properties(
                                                                prop("column", string("The column's header")),
                                                                prop(
                                                                        "type",
                                                                        string("The activity type, lower case with"
                                                                                + " underscores, such as workout"))),
                                                        List.of("column", "type")))),
                                prop(
                                        "provenance",
                                        oneOf(
                                                "How the file's numbers were obtained",
                                                List.of("precise", "estimated", "reconstructed"))),
                                prop(
                                        "explanation",
                                        string("One or two plain sentences for the person on how you read the file"))),
                        List.of(
                                "sheet",
                                "dateColumn",
                                "dateFormat",
                                "kcal",
                                "proteinG",
                                "carbsG",
                                "fatG",
                                "sugarG",
                                "fibreG",
                                "alcohol",
                                "alcoholAs",
                                "notes",
                                "measurements",
                                "activities",
                                "provenance",
                                "explanation")),
                IMPORT_MAP,
                this::proposeMapping);
    }

    private ToolResult proposeMapping(ToolCall call) {
        JsonNode in = call.input();
        List<MeasurementColumn> measurements = new ArrayList<>();
        in.path("measurements")
                .valueStream()
                .forEach(m -> measurements.add(
                        new MeasurementColumn(text(m, "column"), text(m, "typeKey"), text(m, "unit"))));
        List<ActivityColumn> activities = new ArrayList<>();
        in.path("activities")
                .valueStream()
                .forEach(a -> activities.add(new ActivityColumn(text(a, "column"), text(a, "type"))));
        ImportMapping mapping = new ImportMapping(
                text(in, "sheet"),
                text(in, "dateColumn"),
                text(in, "dateFormat"),
                text(in, "kcal"),
                text(in, "proteinG"),
                text(in, "carbsG"),
                text(in, "fatG"),
                text(in, "sugarG"),
                text(in, "fibreG"),
                text(in, "alcohol"),
                enumValue(in, "alcoholAs", AlcoholMeasure.class),
                text(in, "notes"),
                measurements,
                activities,
                enumValue(in, "provenance", Provenance.class),
                in.has("carbsExcludeSugar") && in.get("carbsExcludeSugar").asBoolean());
        ImportsApi.ImportView view =
                imports.proposeBound(call.userId(), call.conversationId(), mapping, text(in, "explanation"));
        ObjectNode content = JsonNodeFactory.instance.objectNode();
        content.put("message", "Stored. The person will check the mapping before anything is imported.");
        content.put("rows", view.rows());
        return ToolResult.ok(
                content,
                AgentEvent.applied(
                        new AgentEvent.Applied("import_mapping_proposed", "Proposed a mapping", null, null)));
    }

    @Bean
    AiTool addImportItemsTool() {
        return new Tool(
                "add_import_items",
                "Add the entries you itemised from the imported days to the import's draft, which the person reviews"
                        + " day by day. Give every item its day's date exactly as given. Food and drink need kcal;"
                        + " activities need a type.",
                object(
                        properties(prop(
                                "items",
                                array(
                                        "The entries, for any of the days in the batch",
                                        object(
                                                properties(
                                                        prop("date", string("The day's date, YYYY-MM-DD, as given")),
                                                        prop("kind", oneOf("What it is", List.of("food", "activity"))),
                                                        prop(
                                                                "description",
                                                                string("Short, such as 'Porridge with banana'")),
                                                        prop("mealSlot", nullableOneOf("For food", SLOTS)),
                                                        prop("time", nullableString("HH:MM if the notes say")),
                                                        prop("quantity", nullableNumber("For food, how much")),
                                                        prop("unit", nullableString("The quantity's unit")),
                                                        prop("kcal", nullableNumber("For food, energy")),
                                                        prop("proteinG", nullableNumber("Grams")),
                                                        prop("carbsG", nullableNumber("Grams")),
                                                        prop("fatG", nullableNumber("Grams")),
                                                        prop("sugarG", nullableNumber("Grams")),
                                                        prop("fibreG", nullableNumber("Grams")),
                                                        prop("alcoholStd", nullableNumber("Standard drinks")),
                                                        prop(
                                                                "activityType",
                                                                nullableString(
                                                                        "For an activity, such as walk or golf")),
                                                        prop("durationMin", nullableNumber("For an activity, minutes")),
                                                        prop(
                                                                "activeKcal",
                                                                nullableNumber("For an activity, active calories")),
                                                        prop("confidence", number("0 to 1")),
                                                        prop(
                                                                "assumptions",
                                                                array("What you assumed", string("One assumption")))),
                                                List.of(
                                                        "date",
                                                        "kind",
                                                        "description",
                                                        "mealSlot",
                                                        "time",
                                                        "quantity",
                                                        "unit",
                                                        "kcal",
                                                        "proteinG",
                                                        "carbsG",
                                                        "fatG",
                                                        "sugarG",
                                                        "fibreG",
                                                        "alcoholStd",
                                                        "activityType",
                                                        "durationMin",
                                                        "activeKcal",
                                                        "confidence",
                                                        "assumptions"))))),
                        List.of("items")),
                IMPORT_MAP,
                this::addItems);
    }

    private ToolResult addItems(ToolCall call) {
        List<JsonNode> items = new ArrayList<>();
        call.input().path("items").valueStream().forEach(items::add);
        if (items.isEmpty()) {
            throw Problems.badRequest("items needs at least one item.");
        }
        if (items.size() > MAX_ITEMS) {
            throw Problems.badRequest("items holds at most " + MAX_ITEMS + " items; split it up.");
        }
        List<ImportService.StagedEntry> entries = new ArrayList<>();
        for (JsonNode item : items) {
            boolean food = "food".equals(text(item, "kind"));
            List<String> assumptions = new ArrayList<>();
            item.path("assumptions")
                    .valueStream()
                    .filter(JsonNode::isString)
                    .limit(10)
                    .forEach(a -> assumptions.add(ImportRows.clip(a.asString(), 200)));
            EntryInput entry = new EntryInput(
                    food ? EntryKind.FOOD : EntryKind.ACTIVITY,
                    date(item, "date"),
                    time(item, "time"),
                    clip(text(item, "description")),
                    Provenance.ESTIMATED,
                    decimal(item, "confidence"),
                    assumptions.isEmpty() ? null : assumptions,
                    food
                            ? new FoodFields(
                                    enumValue(item, "mealSlot", MealSlot.class),
                                    decimal(item, "quantity"),
                                    text(item, "unit"),
                                    decimal(item, "kcal"),
                                    decimal(item, "proteinG"),
                                    decimal(item, "carbsG"),
                                    decimal(item, "fatG"),
                                    decimal(item, "sugarG"),
                                    decimal(item, "fibreG"),
                                    decimal(item, "alcoholStd"),
                                    null)
                            : null,
                    food
                            ? null
                            : new ActivityFields(
                                    text(item, "activityType"),
                                    decimal(item, "durationMin"),
                                    null,
                                    null,
                                    decimal(item, "activeKcal"),
                                    null),
                    null);
            entries.add(new ImportService.StagedEntry(entry, "Itemised from the notes"));
        }
        int added = imports.stageBound(call.userId(), call.conversationId(), entries);
        ObjectNode content = JsonNodeFactory.instance.objectNode();
        content.put("added", added);
        content.put("message", "Added to the draft. Reply in one short line once every day in the batch is done.");
        return ToolResult.ok(content);
    }

    // --- Reading inputs ---

    private static String text(JsonNode in, String field) {
        JsonNode v = in.path(field);
        return v.isString() && !v.asString().isBlank() ? v.asString().strip() : null;
    }

    private static String clip(String text) {
        return text == null ? null : ImportRows.clip(text, 200);
    }

    private static BigDecimal decimal(JsonNode in, String field) {
        JsonNode v = in.path(field);
        if (v.isNull() || v.isMissingNode()) {
            return null;
        }
        if (!v.isNumber()) {
            throw Problems.badRequest(field + " must be a number.");
        }
        return v.decimalValue();
    }

    private static LocalDate date(JsonNode in, String field) {
        String value = text(in, field);
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw Problems.badRequest(field + " must be a date as YYYY-MM-DD.");
        }
    }

    private static LocalTime time(JsonNode in, String field) {
        String value = text(in, field);
        try {
            return value == null ? null : LocalTime.parse(value.length() == 4 ? "0" + value : value);
        } catch (DateTimeParseException e) {
            throw Problems.badRequest(field + " must be a time as HH:MM.");
        }
    }

    private static <E extends Enum<E>> E enumValue(JsonNode in, String field, Class<E> type) {
        String value = text(in, field);
        if (value == null) {
            return null;
        }
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw Problems.badRequest(
                    field + " must be one of " + java.util.Arrays.toString(type.getEnumConstants()) + ".");
        }
    }
}
