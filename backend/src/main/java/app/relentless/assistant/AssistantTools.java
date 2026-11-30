package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.bool;
import static app.relentless.ai.ToolSchemas.nullableInteger;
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
import app.relentless.coach.proposals.ProposalService;
import app.relentless.common.web.Problems;
import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.ChangesetService;
import app.relentless.history.ConflictMode;
import app.relentless.history.HistoryApi;
import app.relentless.library.EstimateCache;
import app.relentless.library.FoodBasis;
import app.relentless.library.LibraryApi;
import app.relentless.library.LibraryService;
import app.relentless.logging.ChangeMeta;
import app.relentless.logging.DayService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.logging.MeasurementTypeService;
import app.relentless.logging.OverrideMetric;
import app.relentless.logging.OverrideMode;
import app.relentless.logging.OverrideService;
import app.relentless.logging.OverridesApi;
import app.relentless.logging.Provenance;
import app.relentless.settings.SettingsService;
import app.relentless.sync.DeviceSummaryService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The assistant's tools for logging, correcting and undoing (SPEC §6.4, FR-NLI-02). Every write
 * goes through the same validated services the app's forms use, with the tool call's idempotency
 * key, so a retried loop never logs twice (§6.6).
 *
 * <p>Claude never does the arithmetic: library foods and activities are scaled here, and unit
 * conversions happen in {@link EntryService} (P2). Known numbers from the library and the estimate
 * cache are reused and counted in the usage ledger (FR-FOOD-09).
 */
@Configuration
class AssistantTools {

    static final Set<String> ASSISTANT = Set.of("assistant");
    static final Set<String> READERS = Set.of("assistant", "backfill", "photo");
    /** Everyday logging saves straight away, from typed or spoken input and from photos (FR-FOOD-01, FR-FOOD-04). */
    static final Set<String> LOGGERS = Set.of("assistant", "photo");

    private static final List<String> SLOTS = List.of("breakfast", "lunch", "dinner", "snack", "drink");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("h:mm a", Locale.forLanguageTag("en-AU"));
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("EEE d MMM", Locale.forLanguageTag("en-AU"));

    private final EntryService entries;
    private final DayService days;
    private final LibraryService library;
    private final EstimateCache cache;
    private final MeasurementTypeService measurementTypes;
    private final ChangesetService changesets;
    private final OverrideService overrides;
    private final SettingsService settings;
    private final ContextService context;
    private final ProposalService proposals;
    private final DeviceSummaryService device;
    private final JsonMapper json;

    AssistantTools(
            EntryService entries,
            DayService days,
            LibraryService library,
            EstimateCache cache,
            MeasurementTypeService measurementTypes,
            ChangesetService changesets,
            OverrideService overrides,
            SettingsService settings,
            ContextService context,
            ProposalService proposals,
            DeviceSummaryService device,
            JsonMapper json) {
        this.entries = entries;
        this.days = days;
        this.library = library;
        this.cache = cache;
        this.measurementTypes = measurementTypes;
        this.changesets = changesets;
        this.overrides = overrides;
        this.settings = settings;
        this.context = context;
        this.proposals = proposals;
        this.device = device;
        this.json = json;
    }

    /** A tool defined by its parts. */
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

    // --- Reading ---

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
                    out.set("entries", brief(day.entries()));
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
                    out.set("entries", brief(found.stream().limit(200).toList()));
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
                "Look up the person's own foods, meal templates and estimates they confirmed before. Use it"
                        + " before estimating any food: when it matches, log with its foodItemId, mealTemplateId or"
                        + " cacheId instead of estimating again.",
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
                    }
                    ArrayNode meals = out.putArray("meals");
                    for (LibraryApi.MealTemplateView m : library.searchMeals(call.userId(), query)) {
                        ObjectNode n = meals.addObject();
                        n.put("mealTemplateId", m.id().toString());
                        n.put("name", m.name());
                        n.put("kcal", m.kcal());
                        n.put("items", m.items().size());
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

    // --- Logging ---

    @Bean
    AiTool logFoodTool() {
        Map<String, Object> item = object(
                properties(
                        prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                        prop("time", nullableString("Local time HH:MM, if known")),
                        prop("description", string("What it is and how much, as the person would say it")),
                        prop("mealSlot", nullableOneOf("Meal; null to infer from the time", SLOTS)),
                        prop("quantity", nullableNumber("How much: grams, millilitres or a count")),
                        prop("unit", nullableString("Unit of quantity, such as g, ml, piece")),
                        prop("kcal", nullableNumber("Energy for the amount eaten; null when foodItemId is set")),
                        prop("proteinG", nullableNumber("Protein, g")),
                        prop("carbsG", nullableNumber("Carbohydrate, g")),
                        prop("fatG", nullableNumber("Fat, g")),
                        prop("sugarG", nullableNumber("Sugar, g")),
                        prop("fibreG", nullableNumber("Fibre, g")),
                        prop("alcoholStd", nullableNumber("Alcohol, standard drinks")),
                        prop("confidence", nullableNumber("0 to 1, how sure the estimate is")),
                        prop("assumptions", array("What you assumed", string("An assumption"))),
                        prop("foodItemId", nullableString("A library food to scale instead of estimating"))),
                List.of(
                        "date",
                        "time",
                        "description",
                        "mealSlot",
                        "quantity",
                        "unit",
                        "kcal",
                        "proteinG",
                        "carbsG",
                        "fatG",
                        "sugarG",
                        "fibreG",
                        "alcoholStd",
                        "confidence",
                        "assumptions",
                        "foodItemId"));
        return new Tool(
                "log_food",
                "Log food and drink. Give each item's numbers for the amount actually eaten, or a foodItemId with a"
                        + " quantity and the app scales it. To log a meal template, pass mealTemplateId; to repeat an"
                        + " estimate the person confirmed before, pass cacheId; items may then be empty. phrase is"
                        + " what the person said, so the estimate can be reused next time.",
                object(
                        properties(
                                prop("phrase", string("The person's words for this food")),
                                prop("items", array("The items", item)),
                                prop("mealTemplateId", nullableString("A meal template to log")),
                                prop("cacheId", nullableString("A confirmed estimate to log again"))),
                        List.of("phrase", "items", "mealTemplateId", "cacheId")),
                LOGGERS,
                this::logFood);
    }

    private ToolResult logFood(ToolCall call) {
        JsonNode in = call.input();
        UUID mealId = Inputs.id(in, "mealTemplateId");
        UUID cacheId = Inputs.id(in, "cacheId");
        LocalDate defaultDay = call.day();
        List<EntryInput> inputs = new ArrayList<>();
        int reused = 0;
        boolean estimated = false;
        if (mealId != null) {
            JsonNode first = in.path("items").path(0);
            LocalDate day = or(first.isObject() ? Inputs.date(first, "date") : null, defaultDay);
            inputs.addAll(library.mealEntriesBound(
                    call.userId(), mealId, day, first.isObject() ? Inputs.time(first, "time") : null, null));
            reused++;
        } else if (cacheId != null) {
            LibraryApi.CacheMatch match = cache.search(call.userId(), Inputs.requiredText(in, "phrase")).stream()
                    .filter(m -> m.id().equals(cacheId))
                    .findFirst()
                    .orElseThrow(() -> Problems.badRequest("cacheId doesn't match the phrase; search again."));
            JsonNode first = in.path("items").path(0);
            LocalDate day = or(first.isObject() ? Inputs.date(first, "date") : null, defaultDay);
            var time = first.isObject() ? Inputs.time(first, "time") : null;
            for (EntryInput i : match.items()) {
                inputs.add(new EntryInput(
                        i.kind(),
                        day,
                        time,
                        i.description(),
                        i.provenance(),
                        i.confidence(),
                        i.assumptions(),
                        i.food(),
                        i.activity(),
                        i.measurement()));
            }
            cache.hit(call.userId(), cacheId);
            reused++;
        } else {
            for (JsonNode item : Inputs.items(in, "items", 30)) {
                LocalDate day = or(Inputs.date(item, "date"), defaultDay);
                MealSlot slot = Inputs.enumValue(item, "mealSlot", MealSlot.class);
                UUID foodItemId = Inputs.id(item, "foodItemId");
                if (foodItemId != null) {
                    inputs.add(library.foodEntry(
                            call.userId(),
                            foodItemId,
                            Inputs.number(item, "quantity"),
                            Inputs.text(item, "unit"),
                            day,
                            Inputs.time(item, "time"),
                            slot));
                    reused++;
                    continue;
                }
                BigDecimal kcal = Inputs.number(item, "kcal");
                if (kcal == null) {
                    throw Problems.badRequest("Each item needs kcal, or a foodItemId.");
                }
                estimated = true;
                inputs.add(new EntryInput(
                        EntryKind.FOOD,
                        day,
                        Inputs.time(item, "time"),
                        Inputs.requiredText(item, "description"),
                        call.task().equals("photo") ? Provenance.ESTIMATED : null,
                        Inputs.number(item, "confidence"),
                        Inputs.strings(item, "assumptions"),
                        new EntriesApi.FoodFields(
                                slot,
                                Inputs.number(item, "quantity"),
                                Inputs.text(item, "unit"),
                                kcal,
                                Inputs.number(item, "proteinG"),
                                Inputs.number(item, "carbsG"),
                                Inputs.number(item, "fatG"),
                                Inputs.number(item, "sugarG"),
                                Inputs.number(item, "fibreG"),
                                Inputs.number(item, "alcoholStd"),
                                null),
                        null,
                        null));
            }
        }
        EntriesApi.ChangeResult result = entries.logBound(call.userId(), inputs, meta(call));
        String phrase = Inputs.text(in, "phrase");
        // A photo's words only refine what's in the photo, so they aren't a phrase to reuse an estimate for.
        if (estimated && phrase != null && !"photo".equals(call.task())) {
            // Logging is the person's confirmation: they see the entries, with Undo.
            cache.confirm(call.userId(), phrase, inputs, null);
        }
        return logged(call, result, "entries_logged").withEstimatesReused(reused);
    }

    @Bean
    AiTool logActivityTool() {
        Map<String, Object> item = object(
                properties(
                        prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                        prop("time", nullableString("Local start time HH:MM, if known")),
                        prop("type", string("A key such as steps, walk, run, gym, golf, gardening")),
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
                                        null),
                                null));
                    }
                    return logged(call, entries.logBound(call.userId(), inputs, meta(call)), "entries_logged")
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
                    return logged(call, entries.logBound(call.userId(), inputs, meta(call)), "entries_logged");
                });
    }

    // --- Correcting ---

    @Bean
    AiTool updateEntriesTool() {
        Map<String, Object> change = object(
                properties(
                        prop("id", string("The entry's id, from get_day or get_entries")),
                        prop("date", nullableString("Move it to this day")),
                        prop("time", nullableString("New local time HH:MM")),
                        prop("description", nullableString("New description")),
                        prop("mealSlot", nullableOneOf("New meal", SLOTS)),
                        prop("quantity", nullableNumber("New quantity")),
                        prop("unit", nullableString("Unit of the new quantity")),
                        prop("kcal", nullableNumber("New energy")),
                        prop("proteinG", nullableNumber("New protein")),
                        prop("carbsG", nullableNumber("New carbs")),
                        prop("fatG", nullableNumber("New fat")),
                        prop("sugarG", nullableNumber("New sugar")),
                        prop("fibreG", nullableNumber("New fibre")),
                        prop("alcoholStd", nullableNumber("New standard drinks")),
                        prop("durationMin", nullableNumber("New duration")),
                        prop("steps", nullableInteger("New steps")),
                        prop("activeKcal", nullableNumber("New active calories")),
                        prop("value", nullableNumber("New measurement value")),
                        prop("value2", nullableNumber("New second value")),
                        prop("valueUnit", nullableString("Unit of the new measurement value"))),
                List.of(
                        "id",
                        "date",
                        "time",
                        "description",
                        "mealSlot",
                        "quantity",
                        "unit",
                        "kcal",
                        "proteinG",
                        "carbsG",
                        "fatG",
                        "sugarG",
                        "fibreG",
                        "alcoholStd",
                        "durationMin",
                        "steps",
                        "activeKcal",
                        "value",
                        "value2",
                        "valueUnit"));
        return new Tool(
                "update_entries",
                "Correct entries (\"actually only 300 g\"). Only the fields you give change. When the amount"
                        + " changes, give the new nutrition for the new amount too.",
                object(properties(prop("changes", array("One change per entry", change))), List.of("changes")),
                ASSISTANT,
                call -> {
                    Map<UUID, EntriesApi.EntryPatch> patches = new LinkedHashMap<>();
                    for (JsonNode c : Inputs.items(call.input(), "changes", 30)) {
                        UUID id = required(Inputs.id(c, "id"));
                        patches.put(
                                id,
                                new EntriesApi.EntryPatch(
                                        Inputs.date(c, "date"),
                                        Inputs.time(c, "time"),
                                        null,
                                        Inputs.text(c, "description"),
                                        null,
                                        null,
                                        null,
                                        new EntriesApi.FoodFields(
                                                Inputs.enumValue(c, "mealSlot", MealSlot.class),
                                                Inputs.number(c, "quantity"),
                                                Inputs.text(c, "unit"),
                                                Inputs.number(c, "kcal"),
                                                Inputs.number(c, "proteinG"),
                                                Inputs.number(c, "carbsG"),
                                                Inputs.number(c, "fatG"),
                                                Inputs.number(c, "sugarG"),
                                                Inputs.number(c, "fibreG"),
                                                Inputs.number(c, "alcoholStd"),
                                                null),
                                        new EntriesApi.ActivityFields(
                                                null,
                                                Inputs.number(c, "durationMin"),
                                                Inputs.integer(c, "steps"),
                                                null,
                                                Inputs.number(c, "activeKcal"),
                                                null),
                                        Inputs.number(c, "value") == null && Inputs.number(c, "value2") == null
                                                ? null
                                                : new EntriesApi.MeasurementFields(
                                                        null,
                                                        Inputs.number(c, "value"),
                                                        Inputs.number(c, "value2"),
                                                        null,
                                                        Inputs.text(c, "valueUnit"),
                                                        null)));
                    }
                    return logged(call, entries.updateBound(call.userId(), patches, meta(call)), "entries_changed");
                });
    }

    @Bean
    AiTool deleteEntriesTool() {
        return new Tool(
                "delete_entries",
                "Delete entries (\"remove the beer\"). It's a soft delete the person can undo.",
                object(properties(prop("ids", array("Entry ids", string("An entry id")))), List.of("ids")),
                ASSISTANT,
                call -> {
                    List<UUID> ids = Inputs.strings(call.input(), "ids").stream()
                            .map(s -> {
                                try {
                                    return UUID.fromString(s);
                                } catch (IllegalArgumentException e) {
                                    throw Problems.badRequest("ids must come from a tool result.");
                                }
                            })
                            .toList();
                    return logged(call, entries.deleteBound(call.userId(), ids, meta(call)), "entries_deleted");
                });
    }

    @Bean
    AiTool undoTool() {
        return new Tool(
                "undo",
                "Undo a change: the last one (\"undo that\"), or one by its changesetId. If later changes touched"
                        + " the same entries, it fails; ask the person whether to keep those later changes.",
                object(
                        properties(
                                prop("changesetId", nullableString("A changeset id; null for the last change")),
                                prop(
                                        "keepLaterChanges",
                                        nullableOneOf(
                                                "When later changes touched the same entries",
                                                List.of("keep", "discard")))),
                        List.of("changesetId", "keepLaterChanges")),
                ASSISTANT,
                call -> {
                    UUID id = Inputs.id(call.input(), "changesetId");
                    String keep = Inputs.text(call.input(), "keepLaterChanges");
                    ConflictMode mode = keep == null
                            ? ConflictMode.ASK
                            : "keep".equals(keep) ? ConflictMode.KEEP_LATER : ConflictMode.DISCARD_LATER;
                    HistoryApi.ApplyResult result = id == null
                            ? changesets.undoLast(call.userId(), mode)
                            : changesets.undo(call.userId(), id, mode);
                    return applied(
                            result,
                            "undone",
                            "Undid "
                                    + (result.changeset() == null
                                            ? "nothing"
                                            : result.changeset().description().replaceFirst("^Undo: ", "")));
                });
    }

    @Bean
    AiTool revertTool() {
        return new Tool(
                "revert",
                "Put a day or range of days back exactly as it was at a moment (\"put yesterday back how it was"
                        + " this morning\"). The person sees a preview and taps to confirm.",
                object(
                        properties(
                                prop("from", string("First day, YYYY-MM-DD")),
                                prop("to", nullableString("Last day; null for one day")),
                                prop(
                                        "at",
                                        string(
                                                "The moment to go back to, as an ISO local date-time like 2026-11-28T09:00"))),
                        List.of("from", "to", "at")),
                ASSISTANT,
                call -> {
                    LocalDate from = required(Inputs.date(call.input(), "from"));
                    LocalDate to = or(Inputs.date(call.input(), "to"), from);
                    Instant at;
                    try {
                        at = java.time.LocalDateTime.parse(Inputs.requiredText(call.input(), "at"))
                                .atZone(call.zone())
                                .toInstant();
                    } catch (java.time.format.DateTimeParseException e) {
                        throw Problems.badRequest("at must be a local date-time like 2026-11-28T09:00.");
                    }
                    HistoryApi.RevertScope scope =
                            new HistoryApi.RevertScope(HistoryApi.ScopeKind.RANGE, from, to, null);
                    if (!call.confirmed()) {
                        HistoryApi.ApplyResult preview = changesets.revert(
                                call.userId(), new HistoryApi.RevertRequest(scope, at, true, ConflictMode.ASK));
                        if (preview.changes().isEmpty()) {
                            return ToolResult.ok("Nothing to change: the days are already as they were then.");
                        }
                        return ToolResult.pause(new AgentEvent.Question(
                                call.toolUseId(),
                                "confirm",
                                "Put "
                                        + (from.equals(to)
                                                ? DAY.format(from)
                                                : DAY.format(from) + " to " + DAY.format(to))
                                        + " back as it was at "
                                        + TIME.format(at.atZone(call.zone())).toLowerCase(Locale.ROOT) + "?",
                                List.of(),
                                null,
                                null,
                                null,
                                false,
                                preview.changes().size() + " changes",
                                json.valueToTree(preview)));
                    }
                    HistoryApi.ApplyResult result = changesets.revert(
                            call.userId(), new HistoryApi.RevertRequest(scope, at, false, ConflictMode.DISCARD_LATER));
                    return applied(result, "reverted", "Put the days back as they were");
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
                            meta(call));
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
                                prop("servingNote", nullableString("What one piece or serving is")),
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
                                    required(Inputs.number(in, "kcal")),
                                    Inputs.number(in, "proteinG"),
                                    Inputs.number(in, "carbsG"),
                                    Inputs.number(in, "fatG"),
                                    Inputs.number(in, "sugarG"),
                                    Inputs.number(in, "fibreG"),
                                    Inputs.number(in, "alcoholStd"),
                                    in.path("fromLabel").asBoolean(false) ? Provenance.PRECISE : Provenance.ESTIMATED));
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

    // --- Settings and context: always confirmed first (FR-NLI-06) ---

    @Bean
    AiTool updateSettingsTool() {
        return new Tool(
                "update_settings",
                "Change the person's settings, such as undo.seconds or day.cutoffHour. Reminders are settings too:"
                        + " reminders.<morning|evening|measurements|unlogged>.enabled and .minuteOfDay (minutes"
                        + " after midnight). They see the change and tap to confirm. Values are JSON, such as 20,"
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

    // --- Helpers ---

    private ChangeMeta meta(ToolCall call) {
        ChangeOrigin origin = switch (call.task()) {
            case "photo" -> ChangeOrigin.PHOTO;
            case "backfill" -> ChangeOrigin.BACKFILL;
            default -> ChangeOrigin.CHAT;
        };
        return new ChangeMeta(origin, null, call.idempotencyKey(), call.conversationId(), null, null);
    }

    /** What Claude sees after a write, and the APPLIED event the app shows with Undo. */
    private ToolResult logged(ToolCall call, EntriesApi.ChangeResult result, String kind) {
        ObjectNode out = json.createObjectNode();
        out.put(
                "changesetId",
                result.changesetId() == null ? null : result.changesetId().toString());
        out.set("entries", brief(result.entries()));
        List<LocalDate> dates = result.entries().stream()
                .map(EntriesApi.Entry::occurredOn)
                .distinct()
                .toList();
        if (dates.size() == 1) {
            out.set(
                    "dayTotals",
                    json.valueToTree(days.get(call.userId(), dates.getFirst()).totals()));
        }
        String verb = switch (kind) {
            case "entries_changed" -> "Changed ";
            case "entries_deleted" -> "Removed ";
            default -> "Logged ";
        };
        String summary = verb + summary(call, result.entries());
        return ToolResult.ok(
                out,
                AgentEvent.applied(new AgentEvent.Applied(
                        kind, summary, result.changesetId(), json.valueToTree(result.entries()))));
    }

    private ToolResult applied(HistoryApi.ApplyResult result, String kind, String summary) {
        ObjectNode out = json.createObjectNode();
        out.put("changes", result.changes().size());
        out.put("conflicts", result.conflicts().size());
        if (result.changeset() == null) {
            out.put("message", "Nothing needed changing.");
            return ToolResult.ok(out);
        }
        out.put("changesetId", result.changeset().id().toString());
        return ToolResult.ok(
                out,
                AgentEvent.applied(new AgentEvent.Applied(
                        kind, summary, result.changeset().id(), json.valueToTree(result.changes()))));
    }

    /** "Flat white, Banana at 9:10 am", with the day when it isn't the current one. */
    private static String summary(ToolCall call, List<EntriesApi.Entry> logged) {
        List<String> names = logged.stream().map(EntriesApi.Entry::description).toList();
        String what = names.size() <= 3
                ? String.join(", ", names)
                : String.join(", ", names.subList(0, 3)) + " and " + (names.size() - 3) + " more";
        StringBuilder text = new StringBuilder(what);
        if (!logged.isEmpty()) {
            EntriesApi.Entry first = logged.getFirst();
            if (first.time() != null) {
                text.append(" at ").append(TIME.format(first.time()).toLowerCase(Locale.ROOT));
            }
            if (!first.occurredOn().equals(call.day())) {
                text.append(" on ").append(DAY.format(first.occurredOn()));
            }
        }
        return text.toString();
    }

    /** Entries trimmed to what Claude needs (§6.8). */
    private ArrayNode brief(List<EntriesApi.Entry> list) {
        ArrayNode out = json.createArrayNode();
        for (EntriesApi.Entry e : list) {
            ObjectNode n = out.addObject();
            n.put("id", e.id().toString());
            n.put("kind", e.kind().name().toLowerCase(Locale.ROOT));
            n.put("date", e.occurredOn().toString());
            if (e.time() != null) {
                n.put("time", e.time().toString());
            }
            n.put("description", e.description());
            switch (e.kind()) {
                case FOOD -> {
                    n.put("mealSlot", e.food().mealSlot().name().toLowerCase(Locale.ROOT));
                    n.put("kcal", e.food().kcal());
                    putIfPresent(n, "proteinG", e.food().proteinG());
                    putIfPresent(n, "quantity", e.food().quantity());
                    if (e.food().unit() != null) {
                        n.put("unit", e.food().unit());
                    }
                    putIfPresent(n, "alcoholStd", e.food().alcoholStd());
                }
                case ACTIVITY -> {
                    n.put("type", e.activity().type());
                    putIfPresent(n, "durationMin", e.activity().durationMin());
                    if (e.activity().steps() != null) {
                        n.put("steps", e.activity().steps());
                    }
                    putIfPresent(n, "activeKcal", e.activity().activeKcal());
                    n.put("source", e.source().name().toLowerCase(Locale.ROOT));
                }
                case MEASUREMENT -> {
                    n.put("type", e.measurement().typeKey());
                    putIfPresent(n, "value", e.measurement().value());
                    putIfPresent(n, "value2", e.measurement().value2());
                    n.put("unit", e.measurement().unit());
                }
            }
            if (e.provenance() != null) {
                n.put("provenance", e.provenance().name().toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    private static void putIfPresent(ObjectNode node, String field, BigDecimal value) {
        if (value != null) {
            node.put(field, value);
        }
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

    private static <T> T or(T value, T fallback) {
        return value == null ? fallback : value;
    }

    private static <T> T required(T value) {
        if (value == null) {
            throw Problems.badRequest("A required field is missing.");
        }
        return value;
    }
}
