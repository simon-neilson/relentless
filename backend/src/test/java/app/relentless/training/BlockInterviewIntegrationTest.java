package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.context.ai.ContextModel;
import app.relentless.context.ai.ScriptedContextModel;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Building a block with the coach, with Claude's side scripted (FR-TRN-31 to FR-TRN-38). */
class BlockInterviewIntegrationTest extends IntegrationTest {

    private static final String INTERVIEWS = "/api/v1/block-interviews";

    private static final String PLAN = """
            {"assumptions": [
               {"key": "purpose", "label": "What it's for", "source": "Your goals",
                "prompt": "What's this block for?", "why": "It sets the reps.", "type": "single_choice",
                "options": [{"value": "muscle", "label": "Build muscle"}, {"value": "strength", "label": "Get stronger"}],
                "unit": "", "min": 0, "max": 0, "choices": ["muscle"], "number": 0, "text": "", "yes": false},
               {"key": "days", "label": "Days a week", "source": "A starting point",
                "prompt": "How many days a week?", "why": "One session a day.", "type": "number",
                "options": [], "unit": "days", "min": 1, "max": 7, "choices": [], "number": 3, "text": "", "yes": false},
               {"key": "minutes", "label": "Session length", "source": "A starting point",
                "prompt": "How long should a session be?", "why": "So it fits your day.", "type": "number",
                "options": [], "unit": "min", "min": 20, "max": 180, "choices": [], "number": 60, "text": "", "yes": false}
             ],
             "questions": [
               {"key": "change", "prompt": "What should change from your last block?", "why": "Keeps what works.",
                "type": "single_choice",
                "options": [{"value": "freshen", "label": "Keep the main lifts, freshen the rest"},
                            {"value": "keep", "label": "Keep it all, just progress"}],
                "unit": "", "min": 0, "max": 0, "choices": ["freshen"], "number": 0, "text": "", "yes": false,
                "optional": false},
               {"key": "spare", "prompt": "A question too many", "why": "", "type": "yes_no", "options": [],
                "unit": "", "min": 0, "max": 0, "choices": [], "number": 0, "text": "", "yes": true, "optional": true},
               {"key": "two", "prompt": "Another", "why": "", "type": "yes_no", "options": [],
                "unit": "", "min": 0, "max": 0, "choices": [], "number": 0, "text": "", "yes": true, "optional": true},
               {"key": "three", "prompt": "And another", "why": "", "type": "yes_no", "options": [],
                "unit": "", "min": 0, "max": 0, "choices": [], "number": 0, "text": "", "yes": true, "optional": true},
               {"key": "four", "prompt": "Past the limit", "why": "", "type": "yes_no", "options": [],
                "unit": "", "min": 0, "max": 0, "choices": [], "number": 0, "text": "", "yes": true, "optional": true}
             ]}""";

    @Autowired
    private ScriptedContextModel claude;

    @Autowired
    private JsonMapper json;

    @Test
    void theCoachStatesItsChoicesAsksAFewQuestionsAndDraftsABlockToUse() {
        TrainingFixture f = TrainingFixture.library(api);
        f.createBlock("Block 4");
        TestUser user = f.user;

        claude.answer(user.id(), PLAN);
        JsonNode interview = post(user, INTERVIEWS, Map.of());
        String id = interview.get("id").stringValue();

        // What the coach was told: the context and the brief, with the block it builds on and the
        // exercises it may use by ref (FR-TRN-32).
        ContextModel.Request planned = claude.lastRequest(user.id());
        assertThat(planned.task()).isEqualTo("block_interview");
        assertThat(planned.reference())
                .contains("<brief>")
                .contains("Block 4 (active, 4 weeks")
                .contains("the one this block builds on")
                .contains("| Unilateral Bench Machine |")
                .contains("c:bench_press | Bench Press")
                .contains("<purposes>");
        assertThat(planned.input()).contains("At most 4 questions").contains("\"Block 4\"");

        assertThat(interview.get("fromBlockName").stringValue()).isEqualTo("Block 4");
        JsonNode assumptions = interview.get("assumptions");
        assertThat(assumptions).hasSize(3);
        assertThat(assumptions.get(0).get("answerText").stringValue()).isEqualTo("Build muscle");
        assertThat(assumptions.get(1).get("answerText").stringValue()).isEqualTo("3 days");
        assertThat(assumptions.get(1).get("source").stringValue()).isEqualTo("A starting point");
        assertThat(assumptions.get(1).get("answered").booleanValue()).isFalse();
        // At most training.blockInterview.maxQuestions (4) questions, however many the coach gave.
        assertThat(interview.get("questions")).hasSize(4);
        assertThat(interview.get("nextQuestionId").stringValue()).isEqualTo("q1");
        assertThat(interview.get("draft").isNull()).isTrue();

        // Changing a choice, and answering a question.
        interview = post(user, INTERVIEWS + "/" + id + "/answer", Map.of("itemId", "a2", "number", 4));
        assertThat(interview.get("assumptions").get(1).get("answerText").stringValue())
                .isEqualTo("4 days");
        assertThat(interview.get("assumptions").get(1).get("answered").booleanValue())
                .isTrue();
        interview = post(user, INTERVIEWS + "/" + id + "/answer", Map.of("itemId", "q1", "choices", List.of("keep")));
        assertThat(interview.get("nextQuestionId").stringValue()).isEqualTo("q2");
        assertThat(api.post(INTERVIEWS + "/" + id + "/answer", user.accessToken(), Map.of("itemId", "a2", "number", 9)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(api.post(
                        INTERVIEWS + "/" + id + "/answer",
                        user.accessToken(),
                        Map.of("itemId", "q1", "choices", List.of("made-up"))))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);

        // A draft that names an exercise it wasn't given goes back once, with the reason (FR-TRN-38).
        claude.answer(user.id(), request -> block(request, "L999", 0));
        claude.answer(user.id(), request -> block(request, null, 0));
        interview = post(user, INTERVIEWS + "/" + id + "/draft", null);
        List<ContextModel.Request> calls = claude.requests(user.id());
        ContextModel.Request retry = calls.getLast();
        assertThat(retry.task()).isEqualTo("block_draft");
        assertThat(retry.input())
                .contains("isn't a ref from your_exercises or starter_exercises")
                .contains("days: Days a week → <answer>4 days</answer> (the person's answer)")
                .contains("<answer>Keep it all, just progress</answer>");

        JsonNode draft = interview.get("draft");
        assertThat(draft.get("version").intValue()).isEqualTo(1);
        assertThat(draft.get("name").stringValue()).isEqualTo("Upper/Lower");
        JsonNode upper = draft.get("sessions").get(0);
        JsonNode bench = upper.get("exercises").get(0);
        // A main lift for building muscle: 3 × 5–8 with 3 minutes' rest (block-defaults.json).
        assertThat(bench.get("name").stringValue()).isEqualTo("Unilateral Bench Machine");
        assertThat(bench.get("sets").intValue()).isEqualTo(3);
        assertThat(bench.get("repMin").intValue()).isEqualTo(5);
        assertThat(bench.get("repMax").intValue()).isEqualTo(8);
        assertThat(bench.get("restSeconds").intValue()).isEqualTo(180);
        assertThat(bench.get("isNew").booleanValue()).isFalse();
        JsonNode starter = upper.get("exercises").get(1);
        assertThat(starter.get("name").stringValue()).isEqualTo("Bench Press");
        assertThat(starter.get("exerciseId").isNull()).isTrue();
        assertThat(starter.get("isNew").booleanValue()).isTrue();
        // Its own numbers where the coach gave them: 4 × 10–12, 60 s.
        assertThat(starter.get("sets").intValue()).isEqualTo(4);
        assertThat(starter.get("repMin").intValue()).isEqualTo(10);
        assertThat(starter.get("restSeconds").intValue()).isEqualTo(60);
        // Worked out by the server: 3 × (40 + 180) s + 4 × (40 + 60) s = 1,060 s, about 18 min.
        assertThat(upper.get("minutes").intValue()).isEqualTo(18);
        // Bench Press works the chest: 4 sets a week.
        JsonNode chest = draft.get("groups")
                .valueStream()
                .filter(g -> g.get("groupKey").stringValue().equals("chest"))
                .findFirst()
                .orElseThrow();
        assertThat(chest.get("sets").doubleValue()).isEqualTo(4.0);
        assertThat(draft.get("why").get(0).stringValue()).isEqualTo("Four days to match your choice.");
        assertThat(interview.get("canUndo").booleanValue()).isFalse();

        // Keep refining: the whole block back, with what changed, and Undo (FR-TRN-36).
        claude.answer(user.id(), request -> block(request, null, 0));
        interview = post(user, INTERVIEWS + "/" + id + "/refine", Map.of("text", "shorter sessions please"));
        ContextModel.Request refined = claude.lastRequest(user.id());
        assertThat(refined.input()).contains("<current_block>").contains("<request>shorter sessions please</request>");
        assertThat(interview.get("draft").get("version").intValue()).isEqualTo(2);
        assertThat(interview.get("draft").get("request").stringValue()).isEqualTo("shorter sessions please");
        assertThat(interview.get("canUndo").booleanValue()).isTrue();
        interview = post(user, INTERVIEWS + "/" + id + "/undo", null);
        assertThat(interview.get("draft").get("version").intValue()).isEqualTo(1);

        // Using it hands the builder an unsaved block; the starter exercise joins the library.
        JsonNode block = post(user, INTERVIEWS + "/" + id + "/use", null);
        assertThat(block.get("name").stringValue()).isEqualTo("Upper/Lower");
        assertThat(block.get("weeks").intValue()).isEqualTo(5);
        JsonNode exercises = block.get("sessions").get(0).get("exercises");
        assertThat(exercises.get(0).get("restSeconds").intValue()).isEqualTo(180);
        assertThat(exercises.get(1).get("exerciseId").isNull()).isFalse();
        assertThat(exercises.get(1).get("exerciseName").stringValue()).isEqualTo("Bench Press");
        assertThat(api.body(api.get(INTERVIEWS + "/current", user.accessToken()))
                        .get("interview")
                        .isNull())
                .isTrue();
        assertThat(api.post(INTERVIEWS + "/" + id + "/draft", user.accessToken(), null))
                .hasStatus(HttpStatus.CONFLICT);

        // The export has it, answers and drafts in the clear.
        JsonNode export = api.body(api.post("/api/v1/me/export", user.accessToken(), null));
        assertThat(export.get("sections").get("blockInterviews").get(0).get("drafts"))
                .hasSize(1);
    }

    @Test
    void aSessionOverTheLengthChosenGoesBackOnceToBeTrimmed() {
        TrainingFixture f = TrainingFixture.library(api);
        TestUser user = f.user;
        claude.answer(user.id(), PLAN);
        String id = post(user, INTERVIEWS, Map.of()).get("id").stringValue();
        post(user, INTERVIEWS + "/" + id + "/answer", Map.of("itemId", "a3", "number", 20));

        // 18 min plus 4 more main lifts (11 min each) is far over 20 × 1.1.
        claude.answer(user.id(), request -> block(request, null, 4));
        claude.answer(user.id(), request -> block(request, null, 0));
        JsonNode interview = post(user, INTERVIEWS + "/" + id + "/draft", null);

        assertThat(claude.lastRequest(user.id()).input())
                .contains("Upper takes about 62 min, over the 20 min chosen. Trim it to fit");
        assertThat(interview.get("draft").get("sessions").get(0).get("minutes").intValue())
                .isEqualTo(18);
        // No block yet, so nothing is new.
        assertThat(interview.get("fromBlockName").isNull()).isTrue();
    }

    @Test
    void oneInterviewIsOpenAtATimeAndCanBeThrownAway() {
        TrainingFixture f = TrainingFixture.library(api);
        TestUser user = f.user;
        claude.answer(user.id(), PLAN);
        String first = post(user, INTERVIEWS, Map.of()).get("id").stringValue();
        assertThat(api.body(api.get(INTERVIEWS + "/current", user.accessToken()))
                        .get("interview")
                        .get("id")
                        .stringValue())
                .isEqualTo(first);

        claude.answer(user.id(), PLAN);
        String second = post(user, INTERVIEWS, Map.of()).get("id").stringValue();
        assertThat(api.post(
                        INTERVIEWS + "/" + first + "/answer", user.accessToken(), Map.of("itemId", "a2", "number", 4)))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(api.post(INTERVIEWS + "/" + second + "/refine", user.accessToken(), Map.of("text", "more arms")))
                .hasStatus(HttpStatus.CONFLICT);

        assertThat(api.delete(INTERVIEWS + "/" + second, user.accessToken(), null))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(api.body(api.get(INTERVIEWS + "/current", user.accessToken()))
                        .get("interview")
                        .isNull())
                .isTrue();

        // Someone else's interview isn't there.
        TestUser other = TrainingTestSupport.consentedUser(api);
        assertThat(api.get(INTERVIEWS + "/" + first, other.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
    }

    /**
     * A two-session block: an Upper day with the fixture's bench (a main lift) and the starter
     * Bench Press with numbers of its own, and a Lower day.
     *
     * @param badRef a ref to use in place of the bench's, to fail the checks; null for none
     * @param extraMains more main lifts added to Upper, to make it too long
     */
    private JsonNode block(ContextModel.Request request, String badRef, int extraMains) {
        String bench = badRef != null ? badRef : ref(request.reference(), "Unilateral Bench Machine");
        String squat = ref(request.reference(), "Leg press");
        StringBuilder extras = new StringBuilder();
        for (int i = 0; i < extraMains; i++) {
            extras.append(",{\"ref\": \"")
                    .append(bench)
                    .append("\", \"role\": \"main\", \"sets\": 0, \"repMin\": 0, \"repMax\": 0, \"restSeconds\": -1,"
                            + " \"note\": \"\"}");
        }
        boolean refining = request.input().contains("<current_block>");
        String text = """
                {"purpose": "muscle", "name": "Upper/Lower", "weeks": 5,
                 "sessions": [
                   {"name": "Upper", "exercises": [
                     {"ref": "%s", "role": "main", "sets": 0, "repMin": 0, "repMax": 0, "restSeconds": -1, "note": ""},
                     {"ref": "c:bench_press", "role": "secondary", "sets": 4, "repMin": 10, "repMax": 12,
                      "restSeconds": 60, "note": "Pause at the bottom"}%s]},
                   {"name": "Lower", "exercises": [
                     {"ref": "%s", "role": "main", "sets": 0, "repMin": 0, "repMax": 0, "restSeconds": -1, "note": ""}]}
                 ],
                 "why": ["Four days to match your choice."],
                 "changed": [%s],
                 "question": ""}""".formatted(bench, extras, squat, refining ? "\"Shorter sessions.\"" : "");
        return json.readTree(text);
    }

    private static String ref(String reference, String name) {
        Matcher m =
                Pattern.compile("(L\\d+) \\| " + Pattern.quote(name) + " \\|").matcher(reference);
        assertThat(m.find()).as("a ref for " + name).isTrue();
        return m.group(1);
    }

    private JsonNode post(TestUser user, String path, Object body) {
        MvcTestResult result = api.post(path, user.accessToken(), body);
        assertThat(result).hasStatusOk();
        return api.body(result);
    }
}
