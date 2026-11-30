package app.relentless.assistant;

import static app.relentless.ai.ToolSchemas.array;
import static app.relentless.ai.ToolSchemas.nullableNumber;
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
import app.relentless.common.web.Problems;
import app.relentless.drafts.DraftOrigin;
import app.relentless.drafts.DraftService;
import app.relentless.drafts.DraftsApi;
import app.relentless.library.LibraryService;
import app.relentless.logging.DayService;
import app.relentless.logging.DayStatus;
import app.relentless.logging.EntriesApi;
import app.relentless.logging.EntriesApi.EntryInput;
import app.relentless.logging.EntryKind;
import app.relentless.logging.EntryService;
import app.relentless.logging.MealSlot;
import app.relentless.logging.Provenance;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Tools that propose entries as a draft for the person to review, rather than saving them: back-fill
 * (FR-BACK-03 to FR-BACK-05). Photos of a meal save straight away like any everyday log, with Undo
 * and edit (FR-FOOD-04).
 */
@Configuration
class DraftTools {

    /** Back-fills are reviewed day by day before saving; everyday logs, photos included, save straight away. */
    private static final Set<String> DRAFTING = Set.of("backfill");

    private static final List<String> SLOTS = List.of("breakfast", "lunch", "dinner", "snack", "drink");
    private static final int HISTORY_DAYS = 60;

    private final DraftService drafts;
    private final EntryService entries;
    private final DayService days;
    private final LibraryService library;
    private final JsonMapper json;

    DraftTools(DraftService drafts, EntryService entries, DayService days, LibraryService library, JsonMapper json) {
        this.drafts = drafts;
        this.entries = entries;
        this.days = days;
        this.library = library;
        this.json = json;
    }

    @Bean
    AiTool proposeDraftTool() {
        Map<String, Object> item = object(
                properties(
                        prop("date", string("YYYY-MM-DD")),
                        prop("kind", oneOf("What it is", List.of("food", "activity"))),
                        prop("description", string("What and how much, such as \"Pub dinner: parma and chips\"")),
                        prop("mealSlot", nullableOneOf("For food, the meal", SLOTS)),
                        prop("time", nullableString("Local time HH:MM, if known")),
                        prop("kcal", nullableNumber("For food, the energy eaten")),
                        prop("proteinG", nullableNumber("Protein, g")),
                        prop("carbsG", nullableNumber("Carbs, g")),
                        prop("fatG", nullableNumber("Fat, g")),
                        prop("alcoholStd", nullableNumber("Standard drinks")),
                        prop("activityType", nullableString("For activity, a key such as walk or golf")),
                        prop("durationMin", nullableNumber("For activity, minutes")),
                        prop("activeKcal", nullableNumber("For activity, estimated active calories")),
                        prop("confidence", nullableNumber("0 to 1, how sure")),
                        prop("assumptions", array("What you assumed", string("An assumption"))),
                        prop("foodItemId", nullableString("A library food this is, to scale with quantity")),
                        prop("quantity", nullableNumber("With foodItemId, how much in its basis"))),
                List.of(
                        "date",
                        "kind",
                        "description",
                        "mealSlot",
                        "time",
                        "kcal",
                        "proteinG",
                        "carbsG",
                        "fatG",
                        "alcoholStd",
                        "activityType",
                        "durationMin",
                        "activeKcal",
                        "confidence",
                        "assumptions",
                        "foodItemId",
                        "quantity"));
        Map<String, Object> event = object(
                properties(
                        prop("title", string("Such as \"Trip to Melbourne\"")),
                        prop("body", string("How the period should be treated, in the person's words")),
                        prop("from", string("First day, YYYY-MM-DD")),
                        prop("to", string("Last day, YYYY-MM-DD"))),
                List.of("title", "body", "from", "to"));
        return new AssistantTools.Tool(
                "propose_draft",
                "Propose entries for the person to review day by day before anything is saved. Give every day"
                        + " in the period. Optionally propose an Events"
                        + " context entry for the period, which they approve separately. Then reply in one line"
                        + " that the draft is ready to review.",
                object(
                        properties(
                                prop("title", string("A short title, such as \"Melbourne, 8 to 15 Feb\"")),
                                prop("items", array("The proposed entries", item)),
                                prop("events", array("At most one Events context entry", event))),
                        List.of("title", "items", "events")),
                DRAFTING,
                this::proposeDraft);
    }

    private ToolResult proposeDraft(ToolCall call) {
        DraftOrigin origin = "photo".equals(call.task()) ? DraftOrigin.PHOTO : DraftOrigin.BACKFILL;
        Provenance provenance = origin == DraftOrigin.PHOTO ? Provenance.ESTIMATED : Provenance.RECONSTRUCTED;
        List<DraftService.NewItem> items = new ArrayList<>();
        for (JsonNode item : Inputs.items(call.input(), "items", 400)) {
            LocalDate day = Inputs.date(item, "date");
            if (day == null) {
                throw Problems.badRequest("Every item needs its date.");
            }
            if (day.isAfter(call.day())) {
                throw Problems.badRequest("A draft can't include days after today.");
            }
            String kind = Inputs.requiredText(item, "kind");
            EntryInput input;
            UUID foodItemId = Inputs.id(item, "foodItemId");
            if ("food".equals(kind) && foodItemId != null) {
                EntryInput scaled = library.foodEntry(
                        call.userId(),
                        foodItemId,
                        Inputs.number(item, "quantity"),
                        null,
                        day,
                        Inputs.time(item, "time"),
                        Inputs.enumValue(item, "mealSlot", MealSlot.class));
                input = new EntryInput(
                        scaled.kind(),
                        day,
                        scaled.time(),
                        scaled.description(),
                        provenance,
                        Inputs.number(item, "confidence"),
                        Inputs.strings(item, "assumptions"),
                        scaled.food(),
                        null,
                        null);
            } else if ("food".equals(kind)) {
                BigDecimal kcal = Inputs.number(item, "kcal");
                if (kcal == null) {
                    throw Problems.badRequest("Each food item needs kcal, or a foodItemId.");
                }
                input = new EntryInput(
                        EntryKind.FOOD,
                        day,
                        Inputs.time(item, "time"),
                        Inputs.requiredText(item, "description"),
                        provenance,
                        Inputs.number(item, "confidence"),
                        Inputs.strings(item, "assumptions"),
                        new EntriesApi.FoodFields(
                                Inputs.enumValue(item, "mealSlot", MealSlot.class),
                                null,
                                null,
                                kcal,
                                Inputs.number(item, "proteinG"),
                                Inputs.number(item, "carbsG"),
                                Inputs.number(item, "fatG"),
                                null,
                                null,
                                Inputs.number(item, "alcoholStd"),
                                null),
                        null,
                        null);
            } else if ("activity".equals(kind)) {
                input = new EntryInput(
                        EntryKind.ACTIVITY,
                        day,
                        Inputs.time(item, "time"),
                        Inputs.requiredText(item, "description"),
                        provenance,
                        Inputs.number(item, "confidence"),
                        Inputs.strings(item, "assumptions"),
                        null,
                        new EntriesApi.ActivityFields(
                                Inputs.requiredText(item, "activityType").toLowerCase(Locale.ROOT),
                                Inputs.number(item, "durationMin"),
                                null,
                                null,
                                Inputs.number(item, "activeKcal"),
                                null),
                        null);
            } else {
                throw Problems.badRequest("kind must be food or activity.");
            }
            items.add(new DraftService.NewItem(input, null, null));
        }
        List<DraftService.NewProposal> proposals = new ArrayList<>();
        call.input()
                .path("events")
                .valueStream()
                .limit(1)
                .forEach(e -> proposals.add(new DraftService.NewProposal(
                        DraftsApi.ProposalKind.CONTEXT_EVENT,
                        Inputs.requiredText(e, "title"),
                        Inputs.requiredText(e, "body"),
                        Inputs.date(e, "from"),
                        Inputs.date(e, "to"))));
        DraftsApi.DraftView draft = drafts.createBound(
                call.userId(),
                origin,
                Inputs.requiredText(call.input(), "title"),
                items,
                proposals,
                call.conversationId(),
                null);
        ObjectNode out = json.createObjectNode();
        out.put("draftId", draft.id().toString());
        out.put("days", draft.days().size());
        out.put("items", items.size());
        ObjectNode detail = json.createObjectNode();
        detail.put("draftId", draft.id().toString());
        return ToolResult.ok(
                out,
                AgentEvent.applied(new AgentEvent.Applied(
                        "draft_proposed",
                        draft.title() + ": " + items.size() + (items.size() == 1 ? " item" : " items") + " to review",
                        null,
                        detail)));
    }

    @Bean
    AiTool getTypicalDayTool() {
        return new AssistantTools.Tool(
                "get_typical_day",
                "What a usual day looks like for the person, from their last 60 days of finished, logged days:"
                        + " average energy and alcohol on weekdays and at weekends, and the foods they eat most."
                        + " Use it to estimate a back-filled period from their own history (\"a usual weekday for"
                        + " you is about 2,300 kcal\").",
                object(properties(), List.of()),
                Set.of("backfill"),
                call -> ToolResult.ok(typicalDay(call)));
    }

    private ObjectNode typicalDay(ToolCall call) {
        LocalDate to = call.day().minusDays(1);
        LocalDate from = to.minusDays(HISTORY_DAYS - 1);
        Map<LocalDate, DayStatus> statuses = days.statuses(call.userId(), from, to);
        List<EntriesApi.Entry> food =
                entries.entriesBound(call.userId(), from, to, Set.of(EntryKind.FOOD), false).stream()
                        .filter(e -> statuses.get(e.occurredOn()) == DayStatus.CLOSED)
                        .filter(e -> e.provenance() != Provenance.RECONSTRUCTED)
                        .toList();
        Map<LocalDate, List<EntriesApi.Entry>> byDay =
                food.stream().collect(Collectors.groupingBy(EntriesApi.Entry::occurredOn));
        ObjectNode out = json.createObjectNode();
        out.put("daysUsed", byDay.size());
        out.set("weekday", averages(byDay, false));
        out.set("weekend", averages(byDay, true));
        ArrayNode common = out.putArray("commonFoods");
        food.stream().collect(Collectors.groupingBy(e -> e.description().toLowerCase(Locale.ROOT))).entrySet().stream()
                .sorted(Comparator.comparing(e -> -e.getValue().size()))
                .limit(15)
                .forEach(e -> {
                    EntriesApi.Entry latest = e.getValue().getLast();
                    ObjectNode n = common.addObject();
                    n.put("description", latest.description());
                    n.put("times", e.getValue().size());
                    n.put("kcal", latest.food().kcal());
                    n.put("mealSlot", latest.food().mealSlot().name().toLowerCase(Locale.ROOT));
                    if (latest.food().foodItemId() != null) {
                        n.put("foodItemId", latest.food().foodItemId().toString());
                    }
                });
        if (byDay.isEmpty()) {
            out.put(
                    "note",
                    "No finished, logged days in the last 60 days: estimate from the person's context instead.");
        }
        return out;
    }

    /** Mean energy, protein and alcohol per logged day, worked out here rather than by Claude (P2). */
    private ObjectNode averages(Map<LocalDate, List<EntriesApi.Entry>> byDay, boolean weekend) {
        List<List<EntriesApi.Entry>> chosen = byDay.entrySet().stream()
                .filter(e -> isWeekend(e.getKey()) == weekend)
                .map(Map.Entry::getValue)
                .toList();
        ObjectNode n = json.createObjectNode();
        n.put("days", chosen.size());
        if (chosen.isEmpty()) {
            return n;
        }
        n.put("kcal", mean(chosen, e -> e.food().kcal(), 0));
        n.put("proteinG", mean(chosen, e -> e.food().proteinG(), 0));
        n.put("alcoholStd", mean(chosen, e -> e.food().alcoholStd(), 1));
        return n;
    }

    private static BigDecimal mean(
            List<List<EntriesApi.Entry>> dayEntries,
            java.util.function.Function<EntriesApi.Entry, BigDecimal> figure,
            int scale) {
        BigDecimal total = BigDecimal.ZERO;
        for (List<EntriesApi.Entry> day : dayEntries) {
            for (EntriesApi.Entry e : day) {
                BigDecimal v = figure.apply(e);
                if (v != null) {
                    total = total.add(v);
                }
            }
        }
        return total.divide(BigDecimal.valueOf(dayEntries.size()), scale, RoundingMode.HALF_UP);
    }

    private static boolean isWeekend(LocalDate day) {
        return day.getDayOfWeek() == DayOfWeek.SATURDAY || day.getDayOfWeek() == DayOfWeek.SUNDAY;
    }
}
