package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableOneOf;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;
import static app.relentless.assistant.AssistantTools.LOGGERS;
import static app.relentless.assistant.AssistantTools.SLOTS;
import static app.relentless.assistant.Inputs.or;

import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.ai.TurnWords;
import app.relentless.assistant.AssistantTools.Tool;
import app.relentless.common.web.Problems;
import app.relentless.library.EstimateCache;
import app.relentless.library.FoodEstimates;
import app.relentless.library.LibraryApi;
import app.relentless.library.LibraryService;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import app.relentless.nutrition.Nutritionist;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The assistant's log_food tool (FR-FOOD-01, FR-FOOD-04, FR-FOOD-09): each item's numbers come
 * from a library food, a kept estimate scaled to the amount, the nutritionist, or a label or the
 * person's own words. Claude never does the arithmetic.
 */
@Configuration
class FoodLoggingTools {

    /** Where an item's numbers came from, when not from the nutritionist (FR-FOOD-01). */
    private static final List<String> NUMBERS_FROM = List.of("label", "person", "coach");

    private final EntryService entries;
    private final LibraryService library;
    private final EstimateCache cache;
    private final FoodEstimates foodEstimates;
    private final Nutritionist nutritionist;
    private final TurnWords turnWords;
    private final FoodNumbers numbers;
    private final ToolReplies replies;
    private final JsonMapper json;

    FoodLoggingTools(
            EntryService entries,
            LibraryService library,
            EstimateCache cache,
            FoodEstimates foodEstimates,
            Nutritionist nutritionist,
            TurnWords turnWords,
            FoodNumbers numbers,
            ToolReplies replies,
            JsonMapper json) {
        this.entries = entries;
        this.library = library;
        this.cache = cache;
        this.foodEstimates = foodEstimates;
        this.nutritionist = nutritionist;
        this.turnWords = turnWords;
        this.numbers = numbers;
        this.replies = replies;
        this.json = json;
    }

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
                        prop(
                                "quantity",
                                nullableNumber("How much: grams, millilitres or a count; for a library food with a"
                                        + " serve, a number of serves, with unit \"serve\"")),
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
        boolean on = numbers.bound(call.userId(), () -> nutritionist.isOn(call.userId()));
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
            if (!on || !FoodNumbers.needsEstimate(item)) {
                continue;
            }
            Optional<FoodEstimates.Match> kept = numbers.bound(
                    call.userId(),
                    () -> foodEstimates.find(
                            call.userId(),
                            FoodNumbers.foodOf(item),
                            Inputs.number(item, "quantity"),
                            Inputs.text(item, "unit")));
            if (kept.isPresent() && (photo || FoodEstimates.mentions(said, FoodNumbers.foodOf(item)))) {
                FoodEstimates.Match m = kept.get();
                BigDecimal perDrink = numbers.bound(call.userId(), () -> nutritionist.gramsPerDrink(call.userId()));
                ObjectNode slot = numbers.estimateNode(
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
                    FoodNumbers.foodOf(item),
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
                ObjectNode slot = numbers.estimateNode(e.nutrients(), e.kcal(), e.confidence(), e.assumptions());
                slot.put("source", "nutritionist");
                slot.put("model", result.model());
                slot.put("alreadyLogged", e.alreadyLogged());
                slots.set(asked.get(k), slot);
            }
        }
        return call.withPrepared(prepared);
    }

    /** What a log_food call is logging, gathered item by item. */
    private static final class FoodLog {
        final List<EntryInput> inputs = new ArrayList<>();

        /** Items the nutritionist found already logged from an earlier message, so left out. */
        final List<String> leftOut = new ArrayList<>();

        /** Library foods, meals and kept or confirmed estimates used instead of a new estimate. */
        int reused;

        /** Who made the numbers: the nutritionist's model, or where the given numbers came from. */
        String estimatedBy;
    }

    /** An item's numbers, wherever they came from. */
    private record FoodFigures(
            FoodEstimates.Nutrients nutrients,
            BigDecimal kcal,
            BigDecimal confidence,
            List<String> assumptions,
            Provenance provenance) {}

    private ToolResult logFood(ToolCall call) {
        JsonNode in = call.input();
        UUID mealId = Inputs.id(in, "mealTemplateId");
        UUID cacheId = Inputs.id(in, "cacheId");
        FoodLog log = new FoodLog();
        if (mealId != null) {
            addMeal(call, mealId, log);
        } else if (cacheId != null) {
            addConfirmedEstimate(call, cacheId, log);
        } else {
            addItems(call, log);
        }
        if (log.inputs.isEmpty()) {
            ObjectNode out = json.createObjectNode();
            out.put(
                    "message",
                    "Nothing logged: " + String.join(", ", log.leftOut) + " is already in today's log from an earlier"
                            + " message, and the person's latest words don't mention it.");
            return ToolResult.ok(out);
        }
        EntriesApi.ChangeResult result = entries.logBound(call.userId(), log.inputs, replies.meta(call));
        String phrase = Inputs.text(in, "phrase");
        // A photo's words only refine what's in the photo, so they aren't a phrase to reuse an estimate for.
        if (log.estimatedBy != null && log.leftOut.isEmpty() && phrase != null && !"photo".equals(call.task())) {
            // Logging is the person's confirmation: they see the entries, with Undo.
            cache.confirm(call.userId(), phrase, log.inputs, log.estimatedBy);
        }
        ToolResult done = replies.logged(call, result, "entries_logged").withEstimatesReused(log.reused);
        if (!log.leftOut.isEmpty() && done.content() instanceof ObjectNode out) {
            out.put(
                    "leftOut",
                    "Not logged, as already in today's log from an earlier message: " + String.join(", ", log.leftOut));
        }
        return done;
    }

    /** A meal template's foods, on the first item's day and time if given. */
    private void addMeal(ToolCall call, UUID mealId, FoodLog log) {
        JsonNode first = call.input().path("items").path(0);
        LocalDate day = or(first.isObject() ? Inputs.date(first, "date") : null, call.day());
        log.inputs.addAll(library.mealEntriesBound(
                call.userId(), mealId, day, first.isObject() ? Inputs.time(first, "time") : null, null));
        log.reused++;
    }

    /** An estimate the person confirmed before, again, on the first item's day and time if given. */
    private void addConfirmedEstimate(ToolCall call, UUID cacheId, FoodLog log) {
        JsonNode in = call.input();
        LibraryApi.CacheMatch match = cache.search(call.userId(), Inputs.requiredText(in, "phrase")).stream()
                .filter(m -> m.id().equals(cacheId))
                .findFirst()
                .orElseThrow(() -> Problems.badRequest("cacheId doesn't match the phrase; search again."));
        JsonNode first = in.path("items").path(0);
        LocalDate day = or(first.isObject() ? Inputs.date(first, "date") : null, call.day());
        var time = first.isObject() ? Inputs.time(first, "time") : null;
        for (EntryInput i : match.items()) {
            log.inputs.add(new EntryInput(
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
        log.reused++;
    }

    /** Each item: a library food scaled, or its numbers from the prepared estimate or as given. */
    private void addItems(ToolCall call, FoodLog log) {
        List<JsonNode> items = Inputs.items(call.input(), "items", 30);
        JsonNode prepared = call.prepared();
        boolean on = prepared == null
                ? nutritionist.isOn(call.userId())
                : prepared.path("on").asBoolean(true);
        BigDecimal perDrink = nutritionist.gramsPerDrink(call.userId());
        for (int index = 0; index < items.size(); index++) {
            JsonNode item = items.get(index);
            LocalDate day = or(Inputs.date(item, "date"), call.day());
            MealSlot slot = Inputs.enumValue(item, "mealSlot", MealSlot.class);
            UUID foodItemId = Inputs.id(item, "foodItemId");
            if (foodItemId != null) {
                log.inputs.add(library.foodEntry(
                        call.userId(),
                        foodItemId,
                        Inputs.number(item, "quantity"),
                        Inputs.text(item, "unit"),
                        day,
                        Inputs.time(item, "time"),
                        slot));
                log.reused++;
                continue;
            }
            String description = Inputs.requiredText(item, "description");
            FoodFigures figures;
            if (FoodNumbers.needsEstimate(item) && on) {
                JsonNode estimate =
                        prepared == null ? null : prepared.path("items").path(index);
                figures = estimated(call, item, estimate, description, log);
                if (figures == null) {
                    continue;
                }
            } else {
                figures = given(call, item, on, perDrink, description, log);
            }
            log.inputs.add(foodEntry(item, day, slot, description, figures));
        }
    }

    /**
     * The numbers prepared for an item from a kept estimate or the nutritionist, keeping a new
     * estimate for next time; null if the nutritionist found it already logged.
     */
    private FoodFigures estimated(ToolCall call, JsonNode item, JsonNode estimate, String description, FoodLog log) {
        if (estimate == null || !estimate.isObject()) {
            throw Problems.badRequest("This item wasn't estimated; send it again.");
        }
        if (estimate.path("alreadyLogged").asBoolean(false)) {
            log.leftOut.add(description);
            return null;
        }
        FoodEstimates.Nutrients n = FoodNumbers.nutrients(estimate);
        BigDecimal confidence = Inputs.number(estimate, "confidence");
        List<String> assumptions =
                FoodNumbers.merged(Inputs.strings(item, "assumptions"), Inputs.strings(estimate, "assumptions"));
        if ("kept".equals(estimate.path("source").asString(""))) {
            foodEstimates.hit(
                    call.userId(), UUID.fromString(estimate.path("keptId").asString()));
            log.reused++;
        } else {
            log.estimatedBy = estimate.path("model").asString(Nutritionist.TASK);
            foodEstimates.remember(
                    call.userId(),
                    FoodNumbers.foodOf(item),
                    description,
                    Inputs.number(item, "quantity"),
                    Inputs.text(item, "unit"),
                    n,
                    confidence,
                    assumptions,
                    log.estimatedBy);
        }
        return new FoodFigures(n, Inputs.number(estimate, "kcal"), confidence, assumptions, photoProvenance(call));
    }

    /**
     * The numbers Claude gave for an item, from a label, the person, or itself when the nutritionist
     * is off; those from a label or the person are kept, so the food scales next time too.
     */
    private FoodFigures given(
            ToolCall call, JsonNode item, boolean on, BigDecimal perDrink, String description, FoodLog log) {
        String from = Inputs.text(item, "numbersFrom");
        if (from == null || ("coach".equals(from) && on)) {
            throw Problems.badRequest(
                    on
                            ? "Leave the numbers to the nutritionist: set numbersFrom to null."
                            : "The nutritionist is off. Give each item's kcal and macros yourself, with"
                                    + " numbersFrom \"coach\".");
        }
        FoodEstimates.Nutrients n = FoodNumbers.nutrients(item);
        BigDecimal kcal = Inputs.number(item, "kcal");
        if (kcal == null) {
            if (n.proteinG() == null || n.carbsG() == null || n.fatG() == null) {
                throw Problems.badRequest("Each item needs kcal, or protein, carbs and fat.");
            }
            kcal = Nutritionist.kcal(n, perDrink);
        }
        BigDecimal confidence = Inputs.number(item, "confidence");
        List<String> assumptions = Inputs.strings(item, "assumptions");
        if (!"coach".equals(from) && n.proteinG() != null && n.carbsG() != null && n.fatG() != null) {
            foodEstimates.remember(
                    call.userId(),
                    FoodNumbers.foodOf(item),
                    description,
                    Inputs.number(item, "quantity"),
                    Inputs.text(item, "unit"),
                    FoodNumbers.withZeros(n),
                    confidence,
                    assumptions,
                    from);
        }
        log.estimatedBy = log.estimatedBy == null ? from : log.estimatedBy;
        Provenance provenance = "label".equals(from) ? Provenance.PRECISE : photoProvenance(call);
        return new FoodFigures(n, kcal, confidence, assumptions, provenance);
    }

    /** A photo's numbers are estimates; otherwise the entry's provenance is left to the log. */
    private static Provenance photoProvenance(ToolCall call) {
        return call.task().equals("photo") ? Provenance.ESTIMATED : null;
    }

    private static EntryInput foodEntry(
            JsonNode item, LocalDate day, MealSlot slot, String description, FoodFigures figures) {
        FoodEstimates.Nutrients n = figures.nutrients();
        return new EntryInput(
                EntryKind.FOOD,
                day,
                Inputs.time(item, "time"),
                description,
                figures.provenance(),
                figures.confidence(),
                figures.assumptions(),
                new EntriesApi.FoodFields(
                        slot,
                        Inputs.number(item, "quantity"),
                        Inputs.text(item, "unit"),
                        figures.kcal(),
                        n.proteinG(),
                        n.carbsG(),
                        n.fatG(),
                        n.sugarG(),
                        n.fibreG(),
                        n.alcoholStd(),
                        null),
                null,
                null);
    }
}
