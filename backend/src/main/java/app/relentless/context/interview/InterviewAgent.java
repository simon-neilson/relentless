package app.relentless.context.interview;

import app.relentless.context.ContextService.SectionText;
import app.relentless.context.CoverageApi;
import app.relentless.context.CoverageStatus;
import app.relentless.context.ai.ContextModel;
import app.relentless.context.ai.Prompts;
import app.relentless.context.ai.Schemas;
import app.relentless.context.interview.InterviewState.Draft;
import app.relentless.context.interview.InterviewState.Option;
import app.relentless.context.interview.InterviewState.Question;
import app.relentless.context.interview.InterviewState.Turn;
import app.relentless.context.targets.TargetProposal;
import app.relentless.stats.YourFigures;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Asks Claude for the interview's next step, and for the draft at the end (FR-INT-02 to FR-INT-06),
 * on the {@code interview} task (Sonnet 5.5, SPEC §6.2).
 *
 * <p>Each request is built afresh from the interview's state. The section, its checklist and the
 * person's Profile go in the cached reference; what has happened so far goes in the input. The
 * person's answers and texts are wrapped and marked as data (FR-CTX-09).
 */
@Component
class InterviewAgent {

    static final Set<String> TYPES = Set.of(
            "single_choice",
            "multiple_choice",
            "number",
            "range",
            "date",
            "date_range",
            "yes_no",
            "short_text",
            "long_text",
            "list");

    private static final int MAX_PROMPT = 400;
    private static final int MAX_OPTIONS = 12;

    private static final Map<String, Object> QUESTION = Schemas.object(
            Schemas.properties(
                    "itemKey", Schemas.string("The checklist item it's about, or empty"),
                    "type",
                            Schemas.oneOf(
                                    "The input to show",
                                    "single_choice",
                                    "multiple_choice",
                                    "number",
                                    "range",
                                    "date",
                                    "date_range",
                                    "yes_no",
                                    "short_text",
                                    "long_text",
                                    "list"),
                    "prompt", Schemas.string("The question"),
                    "why", Schemas.string("Why it's being asked, in one short sentence"),
                    "options",
                            Schemas.array(
                                    "For single_choice and multiple_choice",
                                    Schemas.object(Schemas.properties(
                                            "value", Schemas.string(null), "label", Schemas.string(null)))),
                    "unit", Schemas.string("For number and range"),
                    "min", Schemas.number("For number and range"),
                    "max", Schemas.number("For number and range"),
                    "fields",
                            Schemas.array(
                                    "For list, when there may be several of one thing: the parts of each row",
                                    Schemas.string(null)),
                    "followUp", Schemas.bool("It follows up an earlier answer about the same item")),
            "options",
            "unit",
            "min",
            "max",
            "fields");

    static final Map<String, Object> STEP_SCHEMA = Schemas.object(
            Schemas.properties(
                    "itemUpdates",
                            Schemas.array(
                                    "What the latest answer tells you about the checklist",
                                    Schemas.object(Schemas.properties(
                                            "key", Schemas.string(null),
                                            "status",
                                                    Schemas.oneOf(
                                                            null, "covered", "partial", "not_relevant", "skipped"),
                                            "note", Schemas.string("What you learnt, in the person's words")))),
                    "message", Schemas.string("At most two short sentences to the person, or empty"),
                    "action", Schemas.oneOf(null, "ask", "finish"),
                    "question", QUESTION),
            "question");

    static final Map<String, Object> DRAFT_SCHEMA = Schemas.object(Schemas.properties(
            "bodyMd", Schemas.string("The section text, in Markdown"),
            "covered", Schemas.string("What the section now covers"),
            "missing", Schemas.string("Which core items are still missing, or empty"),
            "targets", Schemas.array("Measurable targets the text implies", TargetProposal.SCHEMA)));

    private final ContextModel model;

    InterviewAgent(ContextModel model) {
        this.model = model;
    }

    /** What the interview knows when it asks Claude. */
    record Context(
            UUID userId,
            UUID interviewId,
            SectionText section,
            SectionText profile,
            CoverageApi.SectionCoverage coverage,
            String focusItemKey,
            int followUpBudget,
            List<YourFigures.YourFigure> figures) {}

    /**
     * What Claude decided: coverage to record, words for the person, and the next question or none.
     *
     * @param closedItem an item the app closed because its follow-up budget ran out; null for none
     */
    record Step(List<ItemUpdate> updates, String message, Question question, String closedItem) {}

    record ItemUpdate(String key, CoverageStatus status, String note) {}

    /**
     * The next step. Call it outside any transaction.
     *
     * @param event what the person just did, in words, such as "The person answered."
     */
    Step next(Context context, InterviewState state, String event) {
        StringBuilder input = new StringBuilder();
        input.append(coverageLines(context, state)).append("\n\n");
        input.append(transcript(state.turns())).append("\n\n");
        if (context.focusItemKey() != null) {
            input.append("Focus only on the item ")
                    .append(context.focusItemKey())
                    .append(" and what it opens up, then finish.\n\n");
        }
        input.append("What just happened: ").append(event).append("\n\nDecide the next step.");

        JsonNode answer = model.generate(new ContextModel.Request(
                context.userId(),
                ContextModel.INTERVIEW,
                Prompts.instructions("interview"),
                reference(context),
                input.toString(),
                STEP_SCHEMA));
        return parse(context, state, answer);
    }

    /** The drafted section. Call it outside any transaction. */
    Draft draft(Context context, InterviewState state) {
        StringBuilder input = new StringBuilder();
        input.append("The section's current text:\n\n")
                .append(Prompts.data("section_text", context.section().bodyMd()))
                .append("\n\n")
                .append(coverageLines(context, state))
                .append("\n\n")
                .append(transcript(state.turns()))
                .append("\n\nDraft the section.");
        JsonNode answer = model.generate(new ContextModel.Request(
                context.userId(),
                ContextModel.INTERVIEW,
                Prompts.instructions("interview_draft"),
                reference(context),
                input.toString(),
                DRAFT_SCHEMA));
        String body = text(answer, "bodyMd");
        if (body.length() > app.relentless.context.ContextApi.MAX_BODY) {
            body = body.substring(0, app.relentless.context.ContextApi.MAX_BODY);
        }
        return new Draft(
                body, text(answer, "covered"), text(answer, "missing"), TargetProposal.listFrom(answer.get("targets")));
    }

    /** The part that stays the same for the whole interview, cached with the instructions (§6.3). */
    private static String reference(Context context) {
        SectionText section = context.section();
        StringBuilder ref = new StringBuilder("# The section\n\n");
        ref.append("Type: ").append(section.type()).append('\n');
        ref.append("Title: ").append(Prompts.escape(section.title())).append('\n');
        if (section.covers() != null) {
            ref.append("Covers: ").append(section.covers()).append('\n');
        }
        ref.append("Follow-up budget per item: ")
                .append(context.followUpBudget())
                .append("\n\n");
        ref.append("# The checklist\n\n");
        for (CoverageApi.CoverageItem item : context.coverage().items()) {
            ref.append("- `")
                    .append(item.key())
                    .append("` (")
                    .append(item.importance().name().toLowerCase(Locale.ROOT))
                    .append("): ")
                    .append(Prompts.escape(item.label()));
            if (!item.hint().isBlank()) {
                ref.append(". ").append(Prompts.escape(item.hint()));
            }
            ref.append('\n');
        }
        ref.append("\n# What the section says now\n\n")
                .append(section.bodyMd().isBlank() ? "Nothing yet." : Prompts.data("section_text", section.bodyMd()))
                .append('\n');
        if (!context.figures().isEmpty()) {
            ref.append("\n# The person's figures (FR-GOAL-14)\n\n")
                    .append("From their own data over the last 30 days. Start goals from these, never from a")
                    .append(" figure for people in general.\n\n");
            for (YourFigures.YourFigure f : context.figures()) {
                ref.append(figureLine(f)).append('\n');
            }
        }
        if (context.profile() != null
                && !context.profile().id().equals(section.id())
                && !context.profile().bodyMd().isBlank()) {
            ref.append("\n# The person's Profile, for background\n\n")
                    .append(Prompts.data("profile_text", context.profile().bodyMd()))
                    .append('\n');
        }
        return ref.toString();
    }

    /** One figure, as the interview reads it: "Steps (activity.steps): average 6,820 a day, ...". */
    static String figureLine(YourFigures.YourFigure f) {
        String unit = f.unit() == null || f.unit().isBlank() ? "" : " " + f.unit();
        String figure = String.format(Locale.ROOT, "%,.1f", f.figure()).replaceAll("\\.0$", "");
        String change = String.format(Locale.ROOT, "%+,.1f", f.change()).replaceAll("\\.0$", "");
        String read = f.kind() == YourFigures.FigureKind.LATEST_TREND
                ? "latest trend " + figure + unit
                : "average " + figure + unit + " a day";
        String moved = switch (f.direction()) {
            case UP -> "heading up (" + change + unit + ")";
            case DOWN -> "heading down (" + change + unit + ")";
            case STEADY -> "holding steady";
        };
        return "- " + Prompts.escape(f.label()) + " (`" + f.metric() + "`): " + read + ", " + moved + ", from "
                + f.days() + " of the last 30 days";
    }

    private static String coverageLines(Context context, InterviewState state) {
        StringBuilder lines = new StringBuilder("Where each item stands now:\n");
        for (CoverageApi.CoverageItem item : context.coverage().items()) {
            long asked = state.turns().stream()
                    .filter(t -> item.key().equals(t.question().itemKey()))
                    .count();
            long left = Math.max(0, context.followUpBudget() + 1 - asked);
            lines.append("- ")
                    .append(item.key())
                    .append(": ")
                    .append(item.status().name().toLowerCase(Locale.ROOT));
            if (state.closedItems().contains(item.key())) {
                lines.append(", closed");
            } else {
                lines.append(", follow-ups left ").append(Math.min(left, context.followUpBudget()));
            }
            lines.append('\n');
        }
        return lines.toString().strip();
    }

    private static String transcript(List<Turn> turns) {
        if (turns.isEmpty()) {
            return "Nothing has been asked yet.";
        }
        StringBuilder text = new StringBuilder();
        int n = 1;
        for (Turn turn : turns) {
            text.append(n++)
                    .append(". [")
                    .append(
                            turn.question().itemKey() == null
                                    ? "general"
                                    : turn.question().itemKey())
                    .append("] Q: ")
                    .append(turn.question().prompt())
                    .append("\n   A: ")
                    .append(
                            switch (turn.kind()) {
                                case ANSWERED -> turn.answer();
                                case SKIPPED -> "(skipped)";
                                case NOT_RELEVANT -> "(not relevant to me)";
                                case ENOUGH -> "(that's enough on this)";
                            })
                    .append('\n');
        }
        return Prompts.data("transcript", text.toString());
    }

    private Step parse(Context context, InterviewState state, JsonNode answer) {
        Set<String> keys = new java.util.HashSet<>();
        context.coverage().items().forEach(item -> keys.add(item.key()));

        List<ItemUpdate> updates = new ArrayList<>();
        JsonNode items = answer.get("itemUpdates");
        if (items != null && items.isArray()) {
            for (JsonNode item : items) {
                String key = text(item, "key");
                CoverageStatus status = status(text(item, "status"));
                if (keys.contains(key) && status != null) {
                    updates.add(new ItemUpdate(key, status, text(item, "note")));
                }
            }
        }
        String message = cut(text(answer, "message"), MAX_PROMPT);
        Question question = "ask".equals(text(answer, "action")) ? question(answer.get("question"), keys) : null;
        if (question != null
                && question.itemKey() != null
                && state.closedItems().contains(question.itemKey())) {
            // Never ask again about an item the person closed.
            question = null;
        }
        return new Step(updates, message, question, null);
    }

    private static Question question(JsonNode node, Set<String> keys) {
        if (node == null || !node.isObject()) {
            return null;
        }
        String prompt = cut(text(node, "prompt"), MAX_PROMPT);
        if (prompt.isEmpty()) {
            return null;
        }
        String type = text(node, "type");
        List<Option> options = new ArrayList<>();
        JsonNode given = node.get("options");
        if (given != null && given.isArray()) {
            for (JsonNode option : given) {
                String label = cut(text(option, "label"), 80);
                String value = cut(text(option, "value"), 80);
                if (!label.isEmpty() && options.size() < MAX_OPTIONS) {
                    options.add(new Option(value.isEmpty() ? label : value, label));
                }
            }
        }
        List<String> fields = new ArrayList<>();
        JsonNode parts = node.get("fields");
        if (parts != null && parts.isArray()) {
            for (JsonNode part : parts) {
                if (part.isString() && !part.stringValue().isBlank() && fields.size() < 6) {
                    fields.add(cut(part.stringValue().strip(), 40));
                }
            }
        }
        if (!TYPES.contains(type)
                || (type.endsWith("_choice") && options.size() < 2)
                || ("list".equals(type) && fields.isEmpty())) {
            // An input the app can't show as asked: let the person type the answer.
            type = "short_text";
        }
        String itemKey = text(node, "itemKey");
        return new Question(
                UUID.randomUUID().toString(),
                keys.contains(itemKey) ? itemKey : null,
                type,
                prompt,
                cut(text(node, "why"), MAX_PROMPT),
                type.endsWith("_choice") ? options : List.of(),
                type.equals("number") || type.equals("range") ? cut(text(node, "unit"), 20) : null,
                number(node, "min"),
                number(node, "max"),
                "list".equals(type) ? fields : List.of(),
                node.has("followUp") && node.get("followUp").asBoolean(false));
    }

    private static CoverageStatus status(String value) {
        return switch (value) {
            case "covered" -> CoverageStatus.COVERED;
            case "partial" -> CoverageStatus.PARTIAL;
            case "not_relevant" -> CoverageStatus.NOT_RELEVANT;
            case "skipped" -> CoverageStatus.SKIPPED;
            default -> null;
        };
    }

    private static Double number(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value != null && value.isNumber() ? value.doubleValue() : null;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node == null ? null : node.get(field);
        return value == null || !value.isString() ? "" : value.stringValue().strip();
    }

    private static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max);
    }
}
