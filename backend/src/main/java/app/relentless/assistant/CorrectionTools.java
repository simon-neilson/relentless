package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.nullableInteger;
import static app.relentless.ai.ToolSchemas.nullableNumber;
import static app.relentless.ai.ToolSchemas.nullableOneOf;
import static app.relentless.ai.ToolSchemas.nullableString;
import static app.relentless.ai.ToolSchemas.object;
import static app.relentless.ai.ToolSchemas.prop;
import static app.relentless.ai.ToolSchemas.properties;
import static app.relentless.ai.ToolSchemas.string;
import static app.relentless.assistant.AssistantTools.ASSISTANT;
import static app.relentless.assistant.AssistantTools.SLOTS;
import static app.relentless.assistant.Inputs.or;
import static app.relentless.assistant.Inputs.required;

import app.relentless.ai.AgentEvent;
import app.relentless.ai.AiTool;
import app.relentless.ai.ToolCall;
import app.relentless.ai.ToolResult;
import app.relentless.assistant.AssistantTools.Tool;
import app.relentless.common.web.Problems;
import app.relentless.history.ChangesetService;
import app.relentless.history.ConflictMode;
import app.relentless.history.HistoryApi;
import app.relentless.library.FoodEstimates;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.nutrition.Nutritionist;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
 * The assistant's tools for correcting, deleting, undoing and reverting (SPEC §6.4, FR-NLI-02,
 * FR-FOOD-06): a food's new amount is rescaled from its own numbers, and a food that's now another
 * food is estimated again.
 */
@Configuration
class CorrectionTools {

    private final EntryService entries;
    private final ChangesetService changesets;
    private final FoodEstimates foodEstimates;
    private final Nutritionist nutritionist;
    private final FoodNumbers numbers;
    private final ToolReplies replies;
    private final JsonMapper json;

    CorrectionTools(
            EntryService entries,
            ChangesetService changesets,
            FoodEstimates foodEstimates,
            Nutritionist nutritionist,
            FoodNumbers numbers,
            ToolReplies replies,
            JsonMapper json) {
        this.entries = entries;
        this.changesets = changesets;
        this.foodEstimates = foodEstimates;
        this.nutritionist = nutritionist;
        this.numbers = numbers;
        this.replies = replies;
        this.json = json;
    }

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
                            description = EntryWords.withNewAmount(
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
                    EntriesApi.ChangeResult result = entries.updateBound(call.userId(), patches, replies.meta(call));
                    return replies.logged(
                            call, result, "entries_changed", "Updated " + EntryWords.changes(before, result.entries()));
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
            ObjectNode slot = correctedNumbers(call, c);
            if (slot != null) {
                slots.set(slots.size() - 1, slot);
                any = true;
            }
        }
        return any ? call.withPrepared(prepared) : call;
    }

    /**
     * New numbers for a food entry whose amount or food changed and whose change gives no nutrition
     * of its own; null when there's nothing to work out.
     */
    private ObjectNode correctedNumbers(ToolCall call, JsonNode c) {
        boolean food = Inputs.text(c, "description") != null || Inputs.text(c, "food") != null;
        boolean amount = Inputs.number(c, "quantity") != null || Inputs.text(c, "unit") != null;
        boolean givesNumbers = NUTRITION.stream()
                .anyMatch(f -> !c.path(f).isNull() && !c.path(f).isMissingNode());
        UUID id = Inputs.id(c, "id");
        if (id == null || givesNumbers || !(food || amount)) {
            return null;
        }
        EntriesApi.Entry entry = numbers.bound(call.userId(), () -> entries.getBound(call.userId(), id));
        if (entry.kind() != EntryKind.FOOD || entry.food() == null) {
            return null;
        }
        EntriesApi.FoodFields was = entry.food();
        BigDecimal quantity = or(Inputs.number(c, "quantity"), was.quantity());
        String unit = Inputs.text(c, "unit") != null ? Inputs.text(c, "unit") : was.unit();
        Optional<FoodEstimates.Amount> before = FoodEstimates.amountOf(was.quantity(), was.unit());
        Optional<FoodEstimates.Amount> after = FoodEstimates.amountOf(quantity, unit);
        if (!food
                && was.quantity() != null
                && before.isPresent()
                && after.isPresent()
                && before.get().basis().equals(after.get().basis())) {
            return rescaled(entry, before.get(), after.get());
        }
        String name = Inputs.text(c, "food") != null
                ? Inputs.text(c, "food")
                : or(Inputs.text(c, "description"), entry.description());
        Optional<FoodEstimates.Match> kept =
                numbers.bound(call.userId(), () -> foodEstimates.find(call.userId(), name, quantity, unit));
        if (kept.isPresent()) {
            FoodEstimates.Match m = kept.get();
            BigDecimal perDrink = numbers.bound(call.userId(), () -> nutritionist.gramsPerDrink(call.userId()));
            ObjectNode slot = numbers.estimateNode(
                    m.nutrients(), Nutritionist.kcal(m.nutrients(), perDrink), m.confidence(), m.assumptions());
            slot.put("source", "kept");
            slot.put("keptId", m.id().toString());
            return slot;
        }
        if (numbers.bound(call.userId(), () -> nutritionist.isOn(call.userId()))) {
            return estimatedAgain(call, c, entry, name, quantity, unit);
        }
        return null;
    }

    /** The same food in another amount: its own numbers, scaled. No AI. */
    private ObjectNode rescaled(EntriesApi.Entry entry, FoodEstimates.Amount before, FoodEstimates.Amount after) {
        EntriesApi.FoodFields was = entry.food();
        BigDecimal factor = after.units().divide(before.units(), java.math.MathContext.DECIMAL64);
        FoodEstimates.Nutrients n = new FoodEstimates.Nutrients(
                FoodNumbers.scaled(was.proteinG(), factor, 1),
                FoodNumbers.scaled(was.carbsG(), factor, 1),
                FoodNumbers.scaled(was.fatG(), factor, 1),
                FoodNumbers.scaled(was.sugarG(), factor, 1),
                FoodNumbers.scaled(was.fibreG(), factor, 1),
                FoodNumbers.scaled(was.alcoholStd(), factor, 2));
        ObjectNode slot = numbers.estimateNode(
                n, FoodNumbers.scaled(was.kcal(), factor, 0), entry.confidence(), entry.assumptions());
        slot.put("source", "scaled");
        return slot;
    }

    /** Another food, or one with no kept estimate: the nutritionist estimates it again, told what it was. */
    private ObjectNode estimatedAgain(
            ToolCall call, JsonNode c, EntriesApi.Entry entry, String name, BigDecimal quantity, String unit) {
        EntriesApi.FoodFields was = entry.food();
        String description = or(Inputs.text(c, "description"), entry.description());
        String previously = entry.description()
                + (was.quantity() == null
                        ? ""
                        : ", " + was.quantity().toPlainString() + (was.unit() == null ? "" : " " + was.unit()));
        Nutritionist.Result result = nutritionist.estimate(
                call.userId(),
                call.conversationId(),
                or(Inputs.date(c, "date"), entry.occurredOn()),
                List.of(new Nutritionist.Item(
                        name,
                        description,
                        quantity,
                        unit,
                        was.mealSlot() == null ? null : was.mealSlot().name().toLowerCase(Locale.ROOT),
                        List.of())),
                false,
                previously);
        Nutritionist.Estimate e = result.estimates().getFirst();
        ObjectNode slot = numbers.estimateNode(e.nutrients(), e.kcal(), e.confidence(), e.assumptions());
        slot.put("source", "nutritionist");
        slot.put("model", result.model());
        slot.put("food", name);
        slot.put("description", description);
        slot.put("quantity", quantity);
        slot.put("unit", unit);
        return slot;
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
                        FoodNumbers.nutrients(estimate),
                        Inputs.number(estimate, "confidence"),
                        Inputs.strings(estimate, "assumptions"),
                        estimate.path("model").asString(Nutritionist.TASK));
            default -> {}
        }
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
                    return replies.logged(
                            call, entries.deleteBound(call.userId(), ids, replies.meta(call)), "entries_deleted");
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
                    return replies.applied(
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
                                                ? EntryWords.DAY.format(from)
                                                : EntryWords.DAY.format(from) + " to " + EntryWords.DAY.format(to))
                                        + " back as it was at "
                                        + EntryWords.TIME
                                                .format(at.atZone(call.zone()))
                                                .toLowerCase(Locale.ROOT) + "?",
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
                    return replies.applied(result, "reverted", "Put the days back as they were");
                });
    }
}
