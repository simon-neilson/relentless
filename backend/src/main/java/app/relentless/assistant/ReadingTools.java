package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.oneOf;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;
import static app.relentless.assistant.AssistantTools.ASSISTANT;
import static app.relentless.assistant.AssistantTools.READERS;
import static app.relentless.assistant.Inputs.required;
import static app.relentless.assistant.ToolReplies.putIfPresent;

import app.relentless.ai.AiTool;
import app.relentless.ai.ToolResult;
import app.relentless.assistant.AssistantTools.Tool;
import app.relentless.common.web.Problems;
import app.relentless.library.EstimateCache;
import app.relentless.library.FoodBasis;
import app.relentless.library.FoodEstimates;
import app.relentless.library.LibraryApi;
import app.relentless.library.LibraryService;
import app.relentless.logging.DayService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MeasurementTypeService;
import app.relentless.nutrition.Nutritionist;
import app.relentless.sync.DeviceSummaryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The assistant's tools for reading the log, the library and measurement types (SPEC §6.4,
 * FR-NLI-02): what Claude looks up before logging or correcting.
 */
@Configuration
class ReadingTools {

    private final EntryService entries;
    private final DayService days;
    private final LibraryService library;
    private final EstimateCache cache;
    private final MeasurementTypeService measurementTypes;
    private final DeviceSummaryService device;
    private final FoodEstimates foodEstimates;
    private final Nutritionist nutritionist;
    private final ToolReplies replies;
    private final JsonMapper json;

    ReadingTools(
            EntryService entries,
            DayService days,
            LibraryService library,
            EstimateCache cache,
            MeasurementTypeService measurementTypes,
            DeviceSummaryService device,
            FoodEstimates foodEstimates,
            Nutritionist nutritionist,
            ToolReplies replies,
            JsonMapper json) {
        this.entries = entries;
        this.days = days;
        this.library = library;
        this.cache = cache;
        this.measurementTypes = measurementTypes;
        this.device = device;
        this.foodEstimates = foodEstimates;
        this.nutritionist = nutritionist;
        this.replies = replies;
        this.json = json;
    }

    @Bean
    AiTool getDayTool() {
        return new Tool(
                "get_day",
                "A day's status, totals and entries with their ids, and the watch's sleep, heart rate and steps"
                        + " by hour where they synced (device, null if none). Use it before correcting or deleting"
                        + " entries.",
                object(properties(prop("date", string("YYYY-MM-DD"))), List.of("date")),
                READERS,
                call -> {
                    LocalDate date = required(Inputs.date(call.input(), "date"));
                    EntriesApi.DayView day = days.get(call.userId(), date);
                    ObjectNode out = json.createObjectNode();
                    out.put("date", date.toString());
                    out.put("status", day.status().name().toLowerCase(Locale.ROOT));
                    out.set("totals", json.valueToTree(day.totals()));
                    out.set("entries", replies.brief(day.entries()));
                    // Only the types the registry lets Claude see (FR-DEV-02).
                    out.set(
                            "device",
                            device.dailyBound(call.userId(), date, date, true).days().stream()
                                    .findFirst()
                                    .<JsonNode>map(json::valueToTree)
                                    .orElse(json.nullNode()));
                    return ToolResult.ok(out);
                });
    }

    @Bean
    AiTool getEntriesTool() {
        return new Tool(
                "get_entries",
                "Entries dated in a range, with their ids, oldest first. Kinds: food, activity, measurement.",
                object(
                        properties(
                                prop("from", string("First day, YYYY-MM-DD")),
                                prop("to", string("Last day, YYYY-MM-DD")),
                                prop(
                                        "kinds",
                                        array(
                                                "Kinds to include; empty for all",
                                                oneOf("Kind", List.of("food", "activity", "measurement"))))),
                        List.of("from", "to", "kinds")),
                READERS,
                call -> {
                    LocalDate from = required(Inputs.date(call.input(), "from"));
                    LocalDate to = required(Inputs.date(call.input(), "to"));
                    if (to.isBefore(from) || from.plusDays(62).isBefore(to)) {
                        throw Problems.badRequest("Ask for at most two months at a time, from before to.");
                    }
                    Set<EntryKind> kinds = Inputs.strings(call.input(), "kinds").stream()
                            .map(k -> EntryKind.valueOf(k.toUpperCase(Locale.ROOT)))
                            .collect(Collectors.toCollection(() -> EnumSet.noneOf(EntryKind.class)));
                    List<EntriesApi.Entry> found = entries.entriesBound(call.userId(), from, to, kinds, false);
                    ObjectNode out = json.createObjectNode();
                    out.set("entries", replies.brief(found.stream().limit(200).toList()));
                    if (found.size() > 200) {
                        out.put("note", "Only the first 200 entries are shown; ask for a shorter range.");
                    }
                    return ToolResult.ok(out);
                });
    }

    @Bean
    AiTool searchFoodLibraryTool() {
        return new Tool(
                "search_food_library",
                "Look up the person's own foods, meal templates, estimates they confirmed before and foods the"
                        + " nutritionist has estimated (knownFoods). Use it before logging any food: when a food,"
                        + " meal or confirmed estimate matches, log with its foodItemId, mealTemplateId or cacheId."
                        + " When a known food matches, log the item with that exact food name and the amount: the"
                        + " app scales its estimate to any amount.",
                object(
                        properties(prop("query", string("Words to look for, such as \"flat white\""))),
                        List.of("query")),
                READERS,
                call -> {
                    String query = Inputs.requiredText(call.input(), "query");
                    ObjectNode out = json.createObjectNode();
                    ArrayNode foods = out.putArray("foods");
                    for (LibraryApi.FoodItemView f : library.searchFoods(call.userId(), query)) {
                        ObjectNode n = foods.addObject();
                        n.put("foodItemId", f.id().toString());
                        n.put("name", f.name());
                        n.put("per", per(f.basis(), f.servingNote()));
                        n.put("kcal", f.kcal());
                        putIfPresent(n, "proteinG", f.proteinG());
                        putIfPresent(n, "carbsG", f.carbsG());
                        putIfPresent(n, "fatG", f.fatG());
                        putIfPresent(n, "alcoholStd", f.alcoholStd());
                        n.put("quantityIn", quantityIn(f.basis()));
                        if (f.serveSize() != null) {
                            // A standard serve: log "two lattes" as quantity 2, unit "serve" (D76).
                            n.put(
                                    "serve",
                                    f.serveSize().toPlainString() + (f.basis() == FoodBasis.PER_100G ? " g" : " ml")
                                            + (f.servingNote() == null ? "" : " (" + f.servingNote() + ")")
                                            + "; log a number of serves with unit \"serve\"");
                        }
                    }
                    ArrayNode meals = out.putArray("meals");
                    for (LibraryApi.MealTemplateView m : library.searchMeals(call.userId(), query)) {
                        ObjectNode n = meals.addObject();
                        n.put("mealTemplateId", m.id().toString());
                        n.put("name", m.name());
                        n.put("kcal", m.kcal());
                        n.put("items", m.items().size());
                    }
                    ArrayNode known = out.putArray("knownFoods");
                    BigDecimal perDrink = nutritionist.gramsPerDrink(call.userId());
                    for (FoodEstimates.Known k : foodEstimates.search(
                            call.userId(),
                            query,
                            p -> app.relentless.nutrition.FoodEnergy.kcal(
                                    p.proteinG(), p.carbsG(), p.fatG(), p.fibreG(), p.alcoholStd(), perDrink))) {
                        ObjectNode n = known.addObject();
                        n.put("food", k.food());
                        n.put("per", k.basis());
                        n.put("kcalPerUnit", k.kcalPerUnit());
                        n.put("description", k.description());
                    }
                    ArrayNode cached = out.putArray("confirmedEstimates");
                    for (LibraryApi.CacheMatch c : cache.search(call.userId(), query)) {
                        ObjectNode n = cached.addObject();
                        n.put("cacheId", c.id().toString());
                        n.put("phrase", c.phrase());
                        n.set(
                                "items",
                                json.valueToTree(c.items().stream()
                                        .map(i -> Map.of(
                                                "description",
                                                i.description(),
                                                "kcal",
                                                i.food() == null || i.food().kcal() == null
                                                        ? BigDecimal.ZERO
                                                        : i.food().kcal()))
                                        .toList()));
                    }
                    return ToolResult.ok(out);
                });
    }

    @Bean
    AiTool searchActivityLibraryTool() {
        return new Tool(
                "search_activity_library",
                "Look up the person's habitual activities and their typical burn. When one matches, log it with"
                        + " its activityItemId instead of estimating.",
                object(properties(prop("query", string("Words to look for, such as \"golf\""))), List.of("query")),
                READERS,
                call -> {
                    ArrayNode found = json.createArrayNode();
                    for (LibraryApi.ActivityItemView a :
                            library.searchActivities(call.userId(), Inputs.requiredText(call.input(), "query"))) {
                        ObjectNode n = found.addObject();
                        n.put("activityItemId", a.id().toString());
                        n.put("name", a.name());
                        n.put("type", a.type());
                        n.put("typicalActiveKcal", a.typicalActiveKcal());
                        n.put("per", a.basis() == app.relentless.library.ActivityBasis.PER_HOUR ? "hour" : "session");
                        putIfPresent(n, "typicalDurationMin", a.typicalDurationMin());
                        n.put("learnedFrom", a.learnedFrom().name().toLowerCase(Locale.ROOT));
                    }
                    ObjectNode out = json.createObjectNode();
                    out.set("activities", found);
                    return ToolResult.ok(out);
                });
    }

    @Bean
    AiTool getMeasurementTypesTool() {
        return new Tool(
                "get_measurement_types",
                "The person's measurement types: keys, units, aliases and what each measures. Use it to match"
                        + " words like \"belly\" to a type.",
                object(properties(), List.of()),
                ASSISTANT,
                call -> {
                    ArrayNode out = json.createArrayNode();
                    measurementTypes.list(call.userId()).types().stream()
                            .filter(t -> t.archivedAt() == null)
                            .forEach(t -> {
                                ObjectNode n = out.addObject();
                                n.put("key", t.key());
                                n.put("label", t.label());
                                n.put("unit", t.unit());
                                n.put("kind", t.valueKind().name().toLowerCase(Locale.ROOT));
                                n.set("aliases", json.valueToTree(t.aliases()));
                                n.set("alsoAccepts", json.valueToTree(t.accepts()));
                                n.put("what", t.definition().what());
                            });
                    ObjectNode result = json.createObjectNode();
                    result.set("types", out);
                    return ToolResult.ok(result);
                });
    }

    private static String per(FoodBasis basis, String note) {
        String per = switch (basis) {
            case PER_100G -> "100 g";
            case PER_100ML -> "100 ml";
            case PER_PIECE -> "piece";
            case PER_SERVING -> "serving";
        };
        return note == null ? per : per + " (" + note + ")";
    }

    private static String quantityIn(FoodBasis basis) {
        return switch (basis) {
            case PER_100G -> "grams";
            case PER_100ML -> "millilitres";
            case PER_PIECE -> "pieces";
            case PER_SERVING -> "servings";
        };
    }
}
