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
import app.relentless.ai.TurnWords;
import app.relentless.coach.proposals.ProposalService;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.web.Problems;
import app.relentless.context.ContextApi;
import app.relentless.context.ContextService;
import app.relentless.history.ChangeOrigin;
import app.relentless.history.ChangesetService;
import app.relentless.history.ConflictMode;
import app.relentless.history.HistoryApi;
import app.relentless.library.EstimateCache;
import app.relentless.library.FoodBasis;
import app.relentless.library.FoodEstimates;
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
import app.relentless.nutrition.Nutritionist;
import app.relentless.sessions.SessionRegistry;
import app.relentless.sessions.SessionRegistryService;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionTemplate;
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
    private final SessionRegistryService sessionTypes;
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
    private final FoodEstimates foodEstimates;
    private final Nutritionist nutritionist;
    private final TurnWords turnWords;
    private final RowLevelSecurity rowLevelSecurity;
    private final TransactionTemplate transactions;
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
            FoodEstimates foodEstimates,
            Nutritionist nutritionist,
            TurnWords turnWords,
            RowLevelSecurity rowLevelSecurity,
            TransactionTemplate transactions,
            JsonMapper json,
            SessionRegistryService sessionTypes) {
        this.sessionTypes = sessionTypes;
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
        this.foodEstimates = foodEstimates;
        this.nutritionist = nutritionist;
        this.turnWords = turnWords;
        this.rowLevelSecurity = rowLevelSecurity;
        this.transactions = transactions;
        this.json = json;
    }

    /** A tool defined by its parts. */
    record Tool(
            String name,
            String description,
            Map<String, Object> inputSchema,
            Set<String> tasks,
            Function<ToolCall, ToolResult> runner,
            java.util.function.UnaryOperator<ToolCall> preparer)
            implements AiTool {

        Tool(
                String name,
                String description,
                Map<String, Object> inputSchema,
                Set<String> tasks,
                Function<ToolCall, ToolResult> runner) {
            this(name, description, inputSchema, tasks, runner, call -> call);
        }

        @Override
        public ToolResult run(ToolCall call) {
            return runner.apply(call);
        }

        @Override
        public ToolCall prepare(ToolCall call) {
            return preparer.apply(call);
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

    // --- Logging ---

    /** Where an item's numbers came from, when not from the nutritionist (FR-FOOD-01). */
    private static final List<String> NUMBERS_FROM = List.of("label", "person", "coach");

    @Bean
    AiTool logFoodTool() {
        Map<String, Object> item = object(
                properties(
                        prop("date", nullableString("YYYY-MM-DD; null for the current log day")),
                        prop("time", nullableString("Local time HH:MM, if known")),
                        prop(
                                "food",
                                string("The food itself without the amount, the same words each time, such as"
                                        + " \"flat white, full-cream milk\" or a knownFoods name")),
                        prop("description", string("What it is and how much, as the person would say it")),
                        prop("mealSlot", nullableOneOf("Meal; null to infer from the time", SLOTS)),
                        prop("quantity", nullableNumber("How much: grams, millilitres or a count")),
                        prop("unit", nullableString("Unit of quantity, such as g, ml, cup, piece")),
                        prop(
                                "numbersFrom",
                                nullableOneOf(
                                        "Only when you give the numbers: label (read from a nutrition label),"
                                                + " person (they said them) or coach (only when told the"
                                                + " nutritionist is off). Null for the nutritionist to estimate",
                                        NUMBERS_FROM)),
                        prop("kcal", nullableNumber("Energy for the amount eaten, only with numbersFrom")),
                        prop("proteinG", nullableNumber("Protein, g, only with numbersFrom")),
                        prop("carbsG", nullableNumber("Carbohydrate, g, only with numbersFrom")),
                        prop("fatG", nullableNumber("Fat, g, only with numbersFrom")),
                        prop("sugarG", nullableNumber("Sugar, g, only with numbersFrom")),
                        prop("fibreG", nullableNumber("Fibre, g, only with numbersFrom")),
                        prop("alcoholStd", nullableNumber("Alcohol, standard drinks, only with numbersFrom")),
                        prop("confidence", nullableNumber("0 to 1, how sure you are of the food and amount")),
                        prop(
                                "assumptions",
                                array("What you assumed about the food or amount", string("An assumption"))),
                        prop("foodItemId", nullableString("A library food to scale instead of estimating"))),
                List.of(
                        "date",
                        "time",
                        "food",
                        "description",
                        "mealSlot",
                        "quantity",
                        "unit",
                        "numbersFrom",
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
                "Log food and drink. Give each item's food and amount; the nutritionist estimates its nutrition, or"
                        + " the app scales an estimate it already has for that food. Give numbers yourself only when"
                        + " they're on a label or the person said them (numbersFrom). For a library food, pass its"
                        + " foodItemId with a quantity. To log a meal template, pass mealTemplateId; to repeat an"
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
                this::logFood,
                this::prepareFood);
    }

    /** Whether an item's numbers are to come from the nutritionist or a kept estimate. */
    private static boolean needsEstimate(JsonNode item) {
        String from = Inputs.text(item, "numbersFrom");
        return Inputs.id(item, "foodItemId") == null && !"label".equals(from) && !"person".equals(from);
    }

    /** The key a food's estimate is kept under: its food name, or its description without one. */
    private static String foodOf(JsonNode item) {
        String food = Inputs.text(item, "food");
        return food == null || food.isBlank() ? Inputs.text(item, "description") : food;
    }

    /**
     * Before log_food runs, outside its transaction: each item that needs numbers gets them from a
     * kept estimate for its food, scaled to the amount, or else from the nutritionist, which is
     * asked once for all of them (FR-FOOD-01, FR-FOOD-09).
     */
    private ToolCall prepareFood(ToolCall call) {
        JsonNode in = call.input();
        if (Inputs.id(in, "mealTemplateId") != null || Inputs.id(in, "cacheId") != null) {
            return call;
        }
        List<JsonNode> items = Inputs.items(in, "items", 30);
        ObjectNode prepared = json.createObjectNode();
        boolean on = bound(call.userId(), () -> nutritionist.isOn(call.userId()));
        prepared.put("on", on);
        ArrayNode slots = prepared.putArray("items");
        List<Integer> asked = new ArrayList<>();
        List<Nutritionist.Item> asking = new ArrayList<>();
        LocalDate day = call.day();
        // A kept estimate is used only for a food the person's words mention. One they don't (such as
        // a coffee from an earlier message, or "same again") goes to the nutritionist, which can tell
        // a repeat added by mistake from a second helping.
        boolean photo = "photo".equals(call.task());
        String said = photo || call.conversationId() == null
                ? ""
                : turnWords.saidThisTurn(call.userId(), call.conversationId());
        for (int i = 0; i < items.size(); i++) {
            JsonNode item = items.get(i);
            slots.addNull();
            if (!on || !needsEstimate(item)) {
                continue;
            }
            Optional<FoodEstimates.Match> kept = bound(
                    call.userId(),
                    () -> foodEstimates.find(
                            call.userId(), foodOf(item), Inputs.number(item, "quantity"), Inputs.text(item, "unit")));
            if (kept.isPresent() && (photo || FoodEstimates.mentions(said, foodOf(item)))) {
                FoodEstimates.Match m = kept.get();
                BigDecimal perDrink = bound(call.userId(), () -> nutritionist.gramsPerDrink(call.userId()));
                ObjectNode slot = estimateNode(
                        m.nutrients(), Nutritionist.kcal(m.nutrients(), perDrink), m.confidence(), m.assumptions());
                slot.put("source", "kept");
                slot.put("keptId", m.id().toString());
                slots.set(i, slot);
                continue;
            }
            if (asking.isEmpty()) {
                day = or(Inputs.date(item, "date"), call.day());
            }
            asked.add(i);
            asking.add(new Nutritionist.Item(
                    foodOf(item),
                    Inputs.requiredText(item, "description"),
                    Inputs.number(item, "quantity"),
                    Inputs.text(item, "unit"),
                    Inputs.text(item, "mealSlot"),
                    Inputs.strings(item, "assumptions")));
        }
        if (!asking.isEmpty()) {
            Nutritionist.Result result = nutritionist.estimate(
                    call.userId(), call.conversationId(), day, asking, !"photo".equals(call.task()), null);
            for (int k = 0; k < asked.size(); k++) {
                Nutritionist.Estimate e = result.estimates().get(k);
                ObjectNode slot = estimateNode(e.nutrients(), e.kcal(), e.confidence(), e.assumptions());
                slot.put("source", "nutritionist");
                slot.put("model", result.model());
                slot.put("alreadyLogged", e.alreadyLogged());
                slots.set(asked.get(k), slot);
            }
        }
        return call.withPrepared(prepared);
    }

    private ObjectNode estimateNode(
            FoodEstimates.Nutrients n, BigDecimal kcal, BigDecimal confidence, List<String> assumptions) {
        ObjectNode slot = json.createObjectNode();
        slot.put("kcal", kcal);
        slot.put("proteinG", n.proteinG());
        slot.put("carbsG", n.carbsG());
        slot.put("fatG", n.fatG());
        slot.put("sugarG", n.sugarG());
        slot.put("fibreG", n.fibreG());
        slot.put("alcoholStd", n.alcoholStd());
        if (confidence != null) {
            slot.put("confidence", confidence);
        }
        slot.set("assumptions", json.valueToTree(assumptions == null ? List.of() : assumptions));
        return slot;
    }

    private static FoodEstimates.Nutrients nutrients(JsonNode n) {
        return new FoodEstimates.Nutrients(
                Inputs.number(n, "proteinG"),
                Inputs.number(n, "carbsG"),
                Inputs.number(n, "fatG"),
                Inputs.number(n, "sugarG"),
                Inputs.number(n, "fibreG"),
                Inputs.number(n, "alcoholStd"));
    }

    private ToolResult logFood(ToolCall call) {
        JsonNode in = call.input();
        UUID mealId = Inputs.id(in, "mealTemplateId");
        UUID cacheId = Inputs.id(in, "cacheId");
        LocalDate defaultDay = call.day();
        List<EntryInput> inputs = new ArrayList<>();
        List<String> leftOut = new ArrayList<>();
        int reused = 0;
        String estimatedBy = null;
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
            List<JsonNode> items = Inputs.items(in, "items", 30);
            JsonNode prepared = call.prepared();
            boolean on = prepared == null
                    ? nutritionist.isOn(call.userId())
                    : prepared.path("on").asBoolean(true);
            BigDecimal perDrink = nutritionist.gramsPerDrink(call.userId());
            for (int index = 0; index < items.size(); index++) {
                JsonNode item = items.get(index);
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
                String description = Inputs.requiredText(item, "description");
                JsonNode estimate =
                        prepared == null ? null : prepared.path("items").path(index);
                Provenance provenance = call.task().equals("photo") ? Provenance.ESTIMATED : null;
                FoodEstimates.Nutrients n;
                BigDecimal kcal;
                BigDecimal confidence;
                List<String> assumptions;
                if (needsEstimate(item) && on) {
                    if (estimate == null || !estimate.isObject()) {
                        throw Problems.badRequest("This item wasn't estimated; send it again.");
                    }
                    if (estimate.path("alreadyLogged").asBoolean(false)) {
                        leftOut.add(description);
                        continue;
                    }
                    n = nutrients(estimate);
                    kcal = Inputs.number(estimate, "kcal");
                    confidence = Inputs.number(estimate, "confidence");
                    assumptions = merged(Inputs.strings(item, "assumptions"), Inputs.strings(estimate, "assumptions"));
                    if ("kept".equals(estimate.path("source").asString(""))) {
                        foodEstimates.hit(
                                call.userId(),
                                UUID.fromString(estimate.path("keptId").asString()));
                        reused++;
                    } else {
                        estimatedBy = estimate.path("model").asString(Nutritionist.TASK);
                        foodEstimates.remember(
                                call.userId(),
                                foodOf(item),
                                description,
                                Inputs.number(item, "quantity"),
                                Inputs.text(item, "unit"),
                                n,
                                confidence,
                                assumptions,
                                estimatedBy);
                    }
                } else {
                    String from = Inputs.text(item, "numbersFrom");
                    if (from == null || ("coach".equals(from) && on)) {
                        throw Problems.badRequest(
                                on
                                        ? "Leave the numbers to the nutritionist: set numbersFrom to null."
                                        : "The nutritionist is off. Give each item's kcal and macros yourself, with"
                                                + " numbersFrom \"coach\".");
                    }
                    n = nutrients(item);
                    kcal = Inputs.number(item, "kcal");
                    if (kcal == null) {
                        if (n.proteinG() == null || n.carbsG() == null || n.fatG() == null) {
                            throw Problems.badRequest("Each item needs kcal, or protein, carbs and fat.");
                        }
                        kcal = Nutritionist.kcal(n, perDrink);
                    }
                    confidence = Inputs.number(item, "confidence");
                    assumptions = Inputs.strings(item, "assumptions");
                    if ("label".equals(from)) {
                        provenance = Provenance.PRECISE;
                    }
                    if (!"coach".equals(from) && n.proteinG() != null && n.carbsG() != null && n.fatG() != null) {
                        // Numbers from a label or the person are kept, so the food scales next time too.
                        foodEstimates.remember(
                                call.userId(),
                                foodOf(item),
                                description,
                                Inputs.number(item, "quantity"),
                                Inputs.text(item, "unit"),
                                withZeros(n),
                                confidence,
                                assumptions,
                                from);
                    }
                    estimatedBy = estimatedBy == null ? from : estimatedBy;
                }
                inputs.add(new EntryInput(
                        EntryKind.FOOD,
                        day,
                        Inputs.time(item, "time"),
                        description,
                        provenance,
                        confidence,
                        assumptions,
                        new EntriesApi.FoodFields(
                                slot,
                                Inputs.number(item, "quantity"),
                                Inputs.text(item, "unit"),
                                kcal,
                                n.proteinG(),
                                n.carbsG(),
                                n.fatG(),
                                n.sugarG(),
                                n.fibreG(),
                                n.alcoholStd(),
                                null),
                        null,
                        null));
            }
        }
        if (inputs.isEmpty()) {
            ObjectNode out = json.createObjectNode();
            out.put(
                    "message",
                    "Nothing logged: " + String.join(", ", leftOut) + " is already in today's log from an earlier"
                            + " message, and the person's latest words don't mention it.");
            return ToolResult.ok(out);
        }
        EntriesApi.ChangeResult result = entries.logBound(call.userId(), inputs, meta(call));
        String phrase = Inputs.text(in, "phrase");
        // A photo's words only refine what's in the photo, so they aren't a phrase to reuse an estimate for.
        if (estimatedBy != null && leftOut.isEmpty() && phrase != null && !"photo".equals(call.task())) {
            // Logging is the person's confirmation: they see the entries, with Undo.
            cache.confirm(call.userId(), phrase, inputs, estimatedBy);
        }
        ToolResult done = logged(call, result, "entries_logged").withEstimatesReused(reused);
        if (!leftOut.isEmpty() && done.content() instanceof ObjectNode out) {
            out.put(
                    "leftOut",
                    "Not logged, as already in today's log from an earlier message: " + String.join(", ", leftOut));
        }
        return done;
    }

    private static FoodEstimates.Nutrients withZeros(FoodEstimates.Nutrients n) {
        return new FoodEstimates.Nutrients(
                n.proteinG(),
                n.carbsG(),
                n.fatG(),
                n.sugarG() == null ? BigDecimal.ZERO : n.sugarG(),
                n.fibreG() == null ? BigDecimal.ZERO : n.fibreG(),
                n.alcoholStd() == null ? BigDecimal.ZERO : n.alcoholStd());
    }

    /** The coach's assumptions about the food and amount, then the nutritionist's, without repeats, at most 10. */
    private static List<String> merged(List<String> coach, List<String> nutritionist) {
        java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>(coach);
        all.addAll(nutritionist);
        return all.stream().limit(10).toList();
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

    /** Runs work in its own transaction bound to the user, for a tool's preparation. */
    private <T> T bound(UUID userId, java.util.function.Supplier<T> work) {
        return transactions.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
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
                        prop(
                                "food",
                                nullableString("For a food that's now a different food, the food itself"
                                        + " without the amount; null otherwise")),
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
                        "food",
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
                "Correct entries (\"actually only 300 g\"), or add more of the same to one (\"20 g more\": give"
                        + " the new total). Only the fields you give change. When a food's amount"
                        + " or what it is changes, leave its nutrition null: the app rescales it, or the nutritionist"
                        + " estimates it again. Give nutrition only when the person states it or it's on a label.",
                object(properties(prop("changes", array("One change per entry", change))), List.of("changes")),
                ASSISTANT,
                call -> {
                    Map<UUID, EntriesApi.EntryPatch> patches = new LinkedHashMap<>();
                    List<JsonNode> all = Inputs.items(call.input(), "changes", 30);
                    for (int index = 0; index < all.size(); index++) {
                        JsonNode given = all.get(index);
                        JsonNode estimate = call.prepared() == null
                                ? null
                                : call.prepared().path("changes").path(index);
                        JsonNode c = given;
                        if (estimate != null && estimate.isObject()) {
                            ObjectNode merged = (ObjectNode) given.deepCopy();
                            for (String field :
                                    List.of("kcal", "proteinG", "carbsG", "fatG", "sugarG", "fibreG", "alcoholStd")) {
                                merged.set(field, estimate.get(field));
                            }
                            c = merged;
                            rememberCorrection(call, given, estimate);
                        }
                        UUID id = required(Inputs.id(c, "id"));
                        String description = Inputs.text(c, "description");
                        if (description == null && Inputs.number(c, "quantity") != null) {
                            description = withNewAmount(
                                    entries.getBound(call.userId(), id),
                                    Inputs.number(c, "quantity"),
                                    Inputs.text(c, "unit"));
                        }
                        patches.put(
                                id,
                                new EntriesApi.EntryPatch(
                                        Inputs.date(c, "date"),
                                        Inputs.time(c, "time"),
                                        null,
                                        description,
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
                    List<EntriesApi.Entry> before = patches.keySet().stream()
                            .map(id -> entries.getBound(call.userId(), id))
                            .toList();
                    EntriesApi.ChangeResult result = entries.updateBound(call.userId(), patches, meta(call));
                    return logged(call, result, "entries_changed", "Updated " + changes(before, result.entries()));
                },
                this::prepareCorrections);
    }

    private static final List<String> NUTRITION =
            List.of("kcal", "proteinG", "carbsG", "fatG", "sugarG", "fibreG", "alcoholStd");

    /**
     * Before update_entries runs: a food whose amount changed is rescaled from its own numbers, and
     * one that's now a different food is scaled from a kept estimate or estimated again by the
     * nutritionist (FR-FOOD-06), unless the change gives the nutrition itself.
     */
    private ToolCall prepareCorrections(ToolCall call) {
        List<JsonNode> changes = Inputs.items(call.input(), "changes", 30);
        ObjectNode prepared = json.createObjectNode();
        ArrayNode slots = prepared.putArray("changes");
        boolean any = false;
        for (JsonNode c : changes) {
            slots.addNull();
            boolean food = Inputs.text(c, "description") != null || Inputs.text(c, "food") != null;
            boolean amount = Inputs.number(c, "quantity") != null || Inputs.text(c, "unit") != null;
            boolean numbers = NUTRITION.stream()
                    .anyMatch(f -> !c.path(f).isNull() && !c.path(f).isMissingNode());
            UUID id = Inputs.id(c, "id");
            if (id == null || numbers || !(food || amount)) {
                continue;
            }
            EntriesApi.Entry entry = bound(call.userId(), () -> entries.getBound(call.userId(), id));
            if (entry.kind() != EntryKind.FOOD || entry.food() == null) {
                continue;
            }
            EntriesApi.FoodFields was = entry.food();
            BigDecimal quantity = or(Inputs.number(c, "quantity"), was.quantity());
            String unit = Inputs.text(c, "unit") != null ? Inputs.text(c, "unit") : was.unit();
            BigDecimal perDrink = bound(call.userId(), () -> nutritionist.gramsPerDrink(call.userId()));
            Optional<FoodEstimates.Amount> before = FoodEstimates.amountOf(was.quantity(), was.unit());
            Optional<FoodEstimates.Amount> after = FoodEstimates.amountOf(quantity, unit);
            ObjectNode slot = null;
            if (!food
                    && was.quantity() != null
                    && before.isPresent()
                    && after.isPresent()
                    && before.get().basis().equals(after.get().basis())) {
                // The same food in another amount: its own numbers, scaled. No AI.
                BigDecimal factor = after.get().units().divide(before.get().units(), java.math.MathContext.DECIMAL64);
                FoodEstimates.Nutrients n = new FoodEstimates.Nutrients(
                        scaled(was.proteinG(), factor, 1),
                        scaled(was.carbsG(), factor, 1),
                        scaled(was.fatG(), factor, 1),
                        scaled(was.sugarG(), factor, 1),
                        scaled(was.fibreG(), factor, 1),
                        scaled(was.alcoholStd(), factor, 2));
                slot = estimateNode(n, scaled(was.kcal(), factor, 0), entry.confidence(), entry.assumptions());
                slot.put("source", "scaled");
            } else {
                String name = Inputs.text(c, "food") != null
                        ? Inputs.text(c, "food")
                        : or(Inputs.text(c, "description"), entry.description());
                Optional<FoodEstimates.Match> kept =
                        bound(call.userId(), () -> foodEstimates.find(call.userId(), name, quantity, unit));
                if (kept.isPresent()) {
                    FoodEstimates.Match m = kept.get();
                    slot = estimateNode(
                            m.nutrients(), Nutritionist.kcal(m.nutrients(), perDrink), m.confidence(), m.assumptions());
                    slot.put("source", "kept");
                    slot.put("keptId", m.id().toString());
                } else if (bound(call.userId(), () -> nutritionist.isOn(call.userId()))) {
                    String description = or(Inputs.text(c, "description"), entry.description());
                    Nutritionist.Result result = nutritionist.estimate(
                            call.userId(),
                            call.conversationId(),
                            or(Inputs.date(c, "date"), entry.occurredOn()),
                            List.of(new Nutritionist.Item(
                                    name,
                                    description,
                                    quantity,
                                    unit,
                                    was.mealSlot() == null
                                            ? null
                                            : was.mealSlot().name().toLowerCase(Locale.ROOT),
                                    List.of())),
                            false,
                            entry.description()
                                    + (was.quantity() == null
                                            ? ""
                                            : ", " + was.quantity().toPlainString()
                                                    + (was.unit() == null ? "" : " " + was.unit())));
                    Nutritionist.Estimate e = result.estimates().getFirst();
                    slot = estimateNode(e.nutrients(), e.kcal(), e.confidence(), e.assumptions());
                    slot.put("source", "nutritionist");
                    slot.put("model", result.model());
                    slot.put("food", name);
                    slot.put("description", description);
                    slot.put("quantity", quantity);
                    slot.put("unit", unit);
                }
            }
            if (slot != null) {
                slots.set(slots.size() - 1, slot);
                any = true;
            }
        }
        return any ? call.withPrepared(prepared) : call;
    }

    /** Keeps the nutritionist's estimate from a correction, or counts the reuse of a kept one. */
    private void rememberCorrection(ToolCall call, JsonNode given, JsonNode estimate) {
        switch (estimate.path("source").asString("")) {
            case "kept" ->
                foodEstimates.hit(
                        call.userId(), UUID.fromString(estimate.path("keptId").asString()));
            case "nutritionist" ->
                foodEstimates.remember(
                        call.userId(),
                        estimate.path("food").asString(),
                        estimate.path("description").asString(),
                        Inputs.number(estimate, "quantity"),
                        Inputs.text(estimate, "unit"),
                        nutrients(estimate),
                        Inputs.number(estimate, "confidence"),
                        Inputs.strings(estimate, "assumptions"),
                        estimate.path("model").asString(Nutritionist.TASK));
            default -> {}
        }
    }

    private static BigDecimal scaled(BigDecimal value, BigDecimal factor, int places) {
        return value == null
                ? null
                : value.multiply(factor, java.math.MathContext.DECIMAL64)
                        .setScale(places, java.math.RoundingMode.HALF_EVEN);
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
                        + " after midnight); a reminder of their own is add_reminder. They see the change and tap to"
                        + " confirm. Values are JSON, such as 20,"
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
        String verb = switch (kind) {
            case "entries_changed" -> "Changed ";
            case "entries_deleted" -> "Removed ";
            default -> "Logged ";
        };
        return logged(call, result, kind, verb + summary(call, result.entries()));
    }

    private ToolResult logged(ToolCall call, EntriesApi.ChangeResult result, String kind, String summary) {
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

    /**
     * What a correction changed, for the processed card and the toast (FR-FOOD-10): "potato chips
     * 80 g → 100 g (+108 kcal)", "latte 120 → 90 kcal" or "beer moved to Mon 30 Nov".
     */
    static String changes(List<EntriesApi.Entry> before, List<EntriesApi.Entry> after) {
        Map<UUID, EntriesApi.Entry> was = new LinkedHashMap<>();
        before.forEach(e -> was.put(e.id(), e));
        List<String> parts = new ArrayList<>();
        for (EntriesApi.Entry now : after) {
            EntriesApi.Entry then = was.get(now.id());
            parts.add(then == null ? now.description() : change(then, now));
        }
        return parts.size() <= 3
                ? String.join(", ", parts)
                : String.join(", ", parts.subList(0, 3)) + " and " + (parts.size() - 3) + " more";
    }

    private static String change(EntriesApi.Entry then, EntriesApi.Entry now) {
        if (now.food() != null && then.food() != null) {
            String from = amount(then.food().quantity(), then.food().unit());
            String to = amount(now.food().quantity(), now.food().unit());
            BigDecimal kcalThen = then.food().kcal();
            BigDecimal kcalNow = now.food().kcal();
            boolean kcalChanged = kcalThen != null && kcalNow != null && kcalThen.compareTo(kcalNow) != 0;
            if (!from.equals(to) && !to.isEmpty()) {
                String text = withoutAmounts(now.description(), from, to)
                        + (from.isEmpty() ? " → " : " " + from + " → ")
                        + to;
                if (kcalChanged) {
                    BigDecimal delta = kcalNow.subtract(kcalThen).setScale(0, java.math.RoundingMode.HALF_EVEN);
                    text += " (" + (delta.signum() >= 0 ? "+" : "−")
                            + delta.abs().toPlainString() + " kcal)";
                }
                return text;
            }
            if (kcalChanged) {
                return now.description() + " " + kcalThen.setScale(0, java.math.RoundingMode.HALF_EVEN) + " → "
                        + kcalNow.setScale(0, java.math.RoundingMode.HALF_EVEN) + " kcal";
            }
        }
        if (!now.occurredOn().equals(then.occurredOn())) {
            return now.description() + " moved to " + DAY.format(now.occurredOn());
        }
        if (now.time() != null && !now.time().equals(then.time())) {
            return now.description() + " to " + TIME.format(now.time()).toLowerCase(Locale.ROOT);
        }
        return now.description();
    }

    /** "80 g", "2", or empty with no quantity. */
    private static String amount(BigDecimal quantity, String unit) {
        if (quantity == null) {
            return "";
        }
        String number = quantity.stripTrailingZeros().toPlainString();
        return unit == null || unit.isBlank() ? number : number + " " + unit.strip();
    }

    /**
     * The description with its amount brought up to date ("80 g potato chips" → "100 g potato
     * chips"), when the amount changed and the description says the old one; otherwise null, so it
     * stays as it is.
     */
    static String withNewAmount(EntriesApi.Entry entry, BigDecimal quantity, String unit) {
        if (entry.food() == null || entry.food().quantity() == null) {
            return null;
        }
        String from = amount(entry.food().quantity(), entry.food().unit());
        String to = amount(quantity, unit != null ? unit : entry.food().unit());
        java.util.regex.Matcher m = amountPattern(from).matcher(entry.description());
        if (from.equals(to) || !m.find()) {
            return null;
        }
        return entry.description().substring(0, m.start())
                + to
                + entry.description().substring(m.end());
    }

    /** An amount like "80 g" in a description, with or without the space, not inside another number. */
    private static java.util.regex.Pattern amountPattern(String amount) {
        return java.util.regex.Pattern.compile(
                "(?<![\\d.])" + java.util.regex.Pattern.quote(amount).replace(" ", "\\E\\s*\\Q") + "(?![a-z\\d])",
                java.util.regex.Pattern.CASE_INSENSITIVE);
    }

    /** "80 g potato chips" → "potato chips", so the amounts aren't said twice. */
    static String withoutAmounts(String description, String... amounts) {
        String text = description;
        for (String a : amounts) {
            if (a.isEmpty()) {
                continue;
            }
            text = amountPattern(a).matcher(text).replaceAll(" ");
        }
        text = text.replaceAll("\\s+", " ")
                .replaceAll("^[\\s,·–-]*(?:of\\s+)?", "")
                .replaceAll("[\\s,·–-]+$", "")
                .strip();
        return text.isEmpty() ? description : text;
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
