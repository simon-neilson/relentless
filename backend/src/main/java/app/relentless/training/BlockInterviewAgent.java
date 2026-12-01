package app.relentless.training;

import app.relentless.context.ai.ContextModel;
import app.relentless.context.ai.Schemas;
import app.relentless.training.BlockInterviewState.Answer;
import app.relentless.training.BlockInterviewState.Draft;
import app.relentless.training.BlockInterviewState.DraftExercise;
import app.relentless.training.BlockInterviewState.DraftSession;
import app.relentless.training.BlockInterviewState.Item;
import app.relentless.training.BlockInterviewState.ItemKind;
import app.relentless.training.BlockInterviewState.Option;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Asks Claude for the block interview's choices and questions, on the {@code block_interview} task,
 * and for each version of the block, on {@code block_draft} (SPEC §6.2, FR-TRN-33 to FR-TRN-36).
 *
 * <p>The person's context and the brief go in the cached reference; answers and requests go in the
 * input, wrapped and marked as data (FR-CTX-09). Every answer is held to a JSON schema, and the
 * service checks a draft before anyone sees it (FR-TRN-38).
 */
@Component
class BlockInterviewAgent {

    static final String PLAN_TASK = "block_interview";
    static final String DRAFT_TASK = "block_draft";

    static final Set<String> TYPES = Set.of("single_choice", "multiple_choice", "number", "short_text", "yes_no");
    static final int MAX_ASSUMPTIONS = 6;
    static final int MAX_OPTIONS = 8;
    static final int MAX_WHY = 3;
    static final int MAX_CHANGED = 2;
    private static final int MAX_TEXT = 300;

    private static final String FOLDER = "training/prompts/";
    private static final Map<String, String> PROMPTS = new ConcurrentHashMap<>();

    private static final Map<String, Object> OPTION =
            Schemas.object(Schemas.properties("value", Schemas.string(null), "label", Schemas.string(null)));

    private static Map<String, Object> item(boolean assumption) {
        List<Object> props = new ArrayList<>(List.of(
                "key",
                        Schemas.string("What it's about, in snake_case: purpose, days, minutes, weeks, focus, avoid,"
                                + " change, equipment or your own"),
                "prompt", Schemas.string("The question, as asked when the person changes or answers it"),
                "why", Schemas.string("Why it matters, in one short sentence"),
                "type", Schemas.oneOf(null, "single_choice", "multiple_choice", "number", "short_text", "yes_no"),
                "options", Schemas.array("For single_choice and multiple_choice; empty otherwise", OPTION),
                "unit", Schemas.string("For number, such as days or min; empty otherwise"),
                "min", Schemas.number("For number; 0 otherwise"),
                "max", Schemas.number("For number; 0 otherwise"),
                "choices",
                        Schemas.array("The default: option values picked; empty for other types", Schemas.string(null)),
                "number", Schemas.number("The default for number; 0 otherwise"),
                "text", Schemas.string("The default for short_text; empty otherwise"),
                "yes", Schemas.bool("The default for yes_no; false otherwise")));
        if (assumption) {
            props.addAll(List.of(
                    "label", Schemas.string("What it's about in two or three words, such as Days a week"),
                    "source",
                            Schemas.string(
                                    "Where it came from in a few words, such as Your goals or Training context")));
        } else {
            props.addAll(List.of("optional", Schemas.bool("The block is fine without an answer")));
        }
        return Schemas.object(Schemas.properties(props.toArray()));
    }

    static final Map<String, Object> PLAN_SCHEMA = Schemas.object(Schemas.properties(
            "assumptions", Schemas.array("The choices already made, at most six, most important first", item(true)),
            "questions", Schemas.array("Only what's still open, most important first", item(false))));

    static Map<String, Object> draftSchema(List<String> purposes) {
        Map<String, Object> exercise = Schemas.object(Schemas.properties(
                "ref", Schemas.string("The exercise's ref from your_exercises or starter_exercises"),
                "role", Schemas.oneOf(null, "main", "secondary", "isolation", "other"),
                "sets", Schemas.number("0 for the role's; a number only when the Training context or the person says"),
                "repMin", Schemas.number("0 for the role's"),
                "repMax", Schemas.number("0 for the role's"),
                "restSeconds", Schemas.number("-1 for the role's"),
                "note", Schemas.string("A short note for the builder, or empty")));
        Map<String, Object> session = Schemas.object(Schemas.properties(
                "name", Schemas.string("The session's name, such as Push or Upper"),
                "exercises", Schemas.array("In the order they're done", exercise)));
        return Schemas.object(Schemas.properties(
                "purpose", Schemas.oneOf("What the block is for", purposes.toArray(String[]::new)),
                "name", Schemas.string("Named after its split, such as Push/Pull/Legs"),
                "weeks", Schemas.number("Weeks the block runs, 1 to 12, counting any deload week"),
                "sessions", Schemas.array("One per training day of the week, in order", session),
                "why",
                        Schemas.array(
                                "At most three short lines tying it to the goals and answers", Schemas.string(null)),
                "changed",
                        Schemas.array(
                                "For a change the person asked for: what changed, in one or two lines; empty"
                                        + " otherwise",
                                Schemas.string(null)),
                "question", Schemas.string("A question back when the request is unclear; empty otherwise")));
    }

    private final ContextModel model;

    BlockInterviewAgent(ContextModel model) {
        this.model = model;
    }

    /** The choices and questions, as the coach worked them out. */
    record Plan(List<Item> assumptions, List<Item> questions) {}

    /** Asks for the choices already made and the questions still open (FR-TRN-33). */
    Plan plan(UUID userId, String reference, String fromBlockName, int maxQuestions) {
        String input = "Work out what you'll go with, and what's still open. At most " + maxQuestions
                + " questions."
                + (fromBlockName == null
                        ? ""
                        : " This block follows \"" + BlockInterviewBrief.esc(fromBlockName) + "\".");
        JsonNode answer = model.generate(
                new ContextModel.Request(userId, PLAN_TASK, prompt("block_interview"), reference, input, PLAN_SCHEMA));
        List<Item> assumptions = new ArrayList<>();
        for (JsonNode node : answer.path("assumptions")) {
            Item item = item(node, ItemKind.ASSUMPTION, "a" + (assumptions.size() + 1));
            if (item != null && assumptions.size() < MAX_ASSUMPTIONS) {
                assumptions.add(item);
            }
        }
        List<Item> questions = new ArrayList<>();
        for (JsonNode node : answer.path("questions")) {
            Item item = item(node, ItemKind.QUESTION, "q" + (questions.size() + 1));
            if (item != null && questions.size() < maxQuestions) {
                questions.add(item);
            }
        }
        return new Plan(assumptions, questions);
    }

    /**
     * Asks for a version of the block.
     *
     * @param answers the choices and answers, in words
     * @param current the version to change; null for a first draft
     * @param request what the person asked to change; null for a first draft
     * @param problems what was wrong with the coach's last try, to put right; empty for none
     */
    JsonNode draft(
            UUID userId,
            String reference,
            List<String> purposes,
            String answers,
            String current,
            List<String> earlierRequests,
            String request,
            List<String> problems) {
        StringBuilder input = new StringBuilder();
        input.append("<choices_and_answers>\n").append(answers).append("</choices_and_answers>\n\n");
        if (current != null) {
            input.append("<current_block>\n").append(current).append("</current_block>\n\n");
            if (!earlierRequests.isEmpty()) {
                input.append("Changes already made, oldest first:\n");
                for (String r : earlierRequests) {
                    input.append(data("earlier_request", r)).append('\n');
                }
                input.append('\n');
            }
            input.append("Change the current block as the person asks, and give the whole block back.\n")
                    .append(data("request", request))
                    .append('\n');
        } else {
            input.append("Draft the block.\n");
        }
        if (!problems.isEmpty()) {
            input.append("\nYour last answer had these problems. Put them right:\n");
            for (String p : problems) {
                input.append("- ").append(p).append('\n');
            }
        }
        return model.generate(new ContextModel.Request(
                userId, DRAFT_TASK, prompt("block_draft"), reference, input.toString(), draftSchema(purposes)));
    }

    /** Reads a draft from the coach's answer, without checking it; the service does that. */
    static Draft read(JsonNode answer, int version, String request) {
        List<DraftSession> sessions = new ArrayList<>();
        for (JsonNode s : answer.path("sessions")) {
            List<DraftExercise> exercises = new ArrayList<>();
            for (JsonNode e : s.path("exercises")) {
                exercises.add(new DraftExercise(
                        e.path("ref").asString("").strip(),
                        e.path("role").asString("other"),
                        e.path("sets").asInt(0),
                        e.path("repMin").asInt(0),
                        e.path("repMax").asInt(0),
                        e.path("restSeconds").asInt(-1),
                        clip(e.path("note").asString(""), 300)));
            }
            sessions.add(new DraftSession(clip(s.path("name").asString(""), 40), exercises));
        }
        return new Draft(
                version,
                answer.path("purpose").asString(""),
                clip(answer.path("name").asString(""), 60),
                answer.path("weeks").asInt(0),
                sessions,
                lines(answer.path("why"), MAX_WHY),
                lines(answer.path("changed"), MAX_CHANGED),
                clip(answer.path("question").asString(""), MAX_TEXT),
                request);
    }

    private static Item item(JsonNode node, ItemKind kind, String id) {
        String type = node.path("type").asString("");
        String prompt = clip(node.path("prompt").asString(""), MAX_TEXT);
        if (!TYPES.contains(type) || prompt.isEmpty()) {
            return null;
        }
        List<Option> options = new ArrayList<>();
        for (JsonNode o : node.path("options")) {
            String value = clip(o.path("value").asString(""), 80);
            String label = clip(o.path("label").asString(""), 120);
            if (!value.isEmpty() && !label.isEmpty() && options.size() < MAX_OPTIONS) {
                options.add(new Option(value, label));
            }
        }
        boolean choice = type.equals("single_choice") || type.equals("multiple_choice");
        if (choice && options.isEmpty()) {
            return null;
        }
        List<String> picked = new ArrayList<>();
        for (JsonNode c : node.path("choices")) {
            String value = c.asString("");
            if (options.stream().anyMatch(o -> o.value().equals(value)) && !picked.contains(value)) {
                picked.add(value);
            }
        }
        if (type.equals("single_choice") && picked.size() > 1) {
            picked = List.of(picked.getFirst());
        }
        if (type.equals("single_choice") && picked.isEmpty()) {
            picked = List.of(options.getFirst().value());
        }
        Double min = type.equals("number") ? node.path("min").asDouble(0) : null;
        Double max = type.equals("number") && node.path("max").asDouble(0) > 0
                ? node.path("max").asDouble(0)
                : null;
        Answer defaultAnswer = new Answer(
                type.equals("short_text") ? clip(node.path("text").asString(""), MAX_TEXT) : null,
                choice ? picked : List.of(),
                type.equals("number") ? node.path("number").asDouble(0) : null,
                type.equals("yes_no") ? node.path("yes").asBoolean(false) : null);
        return new Item(
                id,
                kind,
                clip(node.path("key").asString(""), 40),
                kind == ItemKind.ASSUMPTION ? clip(node.path("label").asString(""), 40) : "",
                prompt,
                clip(node.path("why").asString(""), MAX_TEXT),
                kind == ItemKind.ASSUMPTION ? clip(node.path("source").asString(""), 80) : "",
                type,
                options,
                type.equals("number") ? clip(node.path("unit").asString(""), 20) : null,
                min,
                max,
                kind == ItemKind.QUESTION && node.path("optional").asBoolean(false),
                defaultAnswer,
                null);
    }

    private static List<String> lines(JsonNode array, int max) {
        List<String> out = new ArrayList<>();
        for (JsonNode n : array) {
            String line = clip(n.asString(""), MAX_TEXT);
            if (!line.isEmpty() && out.size() < max) {
                out.add(line);
            }
        }
        return out;
    }

    static String clip(String text, int max) {
        String t = text == null ? "" : text.strip();
        return t.length() <= max ? t : t.substring(0, max).strip();
    }

    /** Words the person wrote, wrapped so they read as data (FR-CTX-09). */
    static String data(String tag, String text) {
        return "<" + tag + ">" + BlockInterviewBrief.esc(text == null ? "" : text.strip()) + "</" + tag + ">";
    }

    static String prompt(String name) {
        return PROMPTS.computeIfAbsent(
                name,
                n -> read("block_base.md").strip() + "\n\n" + read(n + ".md").strip());
    }

    private static String read(String file) {
        try (InputStream in = new ClassPathResource(FOLDER + file).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Can't read " + FOLDER + file, e);
        }
    }
}
