package app.relentless.training;

import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.coach.CoachJob;
import app.relentless.context.ai.ContextModel;
import app.relentless.context.ai.ScriptedContextModel;
import app.relentless.support.IntegrationTest;
import app.relentless.support.TestApi.TestUser;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A clinician's plan (FR-TRN-43): a session template marked as set by a clinician. Only the person
 * changes it; the block interview keeps it exactly as it is, and the session review is told not to
 * propose changing it. Made-up names and dates.
 */
class ClinicianPlanIntegrationTest extends IntegrationTest {

    private static final String INTERVIEWS = "/api/v1/block-interviews";
    private static final String KEPT = "Lower/Core";

    private static final String PLAN = """
            {"assumptions": [
               {"key": "purpose", "label": "What it's for", "source": "Your goals",
                "prompt": "What's this block for?", "why": "It sets the reps.", "type": "single_choice",
                "options": [{"value": "muscle", "label": "Build muscle"}], "unit": "", "min": 0, "max": 0,
                "choices": ["muscle"], "number": 0, "text": "", "yes": false}
             ],
             "questions": []}""";

    @Autowired
    private ScriptedContextModel claude;

    @Autowired
    private JsonMapper json;

    @Autowired
    private WorkoutService workouts;

    @Test
    void onlyThePersonChangesAClinicianPlanAndCopiesKeepIt() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = create(f);

        JsonNode kept = session(block, KEPT);
        assertThat(kept.get("clinicianPlan").get("setBy").stringValue()).isEqualTo("A made-up physio");
        assertThat(kept.get("clinicianPlan").get("reviewOn").stringValue()).isEqualTo("2026-12-18");
        assertThat(session(block, "Push").get("clinicianPlan").isNull()).isTrue();

        // A copy keeps it.
        JsonNode copy = api.body(
                api.post("/api/v1/blocks/" + block.get("id").stringValue() + "/copy", f.user.accessToken(), Map.of()));
        assertThat(session(copy, KEPT).get("clinicianPlan").get("setBy").stringValue())
                .isEqualTo("A made-up physio");

        // A plan needs who set it.
        Map<String, Object> bad = request(f);
        sessionInput(bad, KEPT).put("clinicianPlan", Map.of("setBy", " "));
        assertThat(api.post("/api/v1/blocks", f.user.accessToken(), bad)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theBlockInterviewKeepsAClinicianPlanExactlyAsItIs() {
        TrainingFixture f = TrainingFixture.library(api);
        TestUser user = f.user;
        create(f);

        claude.answer(user.id(), PLAN);
        String id = post(user, INTERVIEWS, Map.of()).get("id").stringValue();
        ContextModel.Request planned = claude.lastRequest(user.id());
        assertThat(planned.reference()).contains("Lower/Core [a clinician's plan");

        // The coach drafts its own Lower/Core anyway, with another exercise and more sets.
        claude.answer(user.id(), request -> {
            String bench = ref(request.reference(), "Unilateral Bench Machine");
            String legs = ref(request.reference(), "Leg press");
            return json.readTree("""
                    {"purpose": "muscle", "name": "Next block", "weeks": 4,
                     "sessions": [
                       {"name": "Upper", "exercises": [
                         {"ref": "%s", "role": "main", "sets": 0, "repMin": 0, "repMax": 0, "restSeconds": -1,
                          "note": ""}]},
                       {"name": "lower/core", "exercises": [
                         {"ref": "%s", "role": "main", "sets": 5, "repMin": 3, "repMax": 5, "restSeconds": 240,
                          "note": ""}]}
                     ],
                     "why": [], "changed": [], "question": ""}""".formatted(bench, legs));
        });
        post(user, INTERVIEWS + "/" + id + "/draft", null);
        JsonNode next = post(user, INTERVIEWS + "/" + id + "/use", null);

        List<String> names = new ArrayList<>();
        next.get("sessions").forEach(s -> names.add(s.get("name").stringValue()));
        assertThat(names).containsExactly("Upper", KEPT);
        JsonNode kept = next.get("sessions").get(1);
        assertThat(kept.get("clinicianPlan").get("setBy").stringValue()).isEqualTo("A made-up physio");
        JsonNode only = kept.get("exercises").get(0);
        assertThat(kept.get("exercises")).hasSize(1);
        assertThat(only.get("exerciseId").stringValue()).isEqualTo(f.id("Bulgarian Split Squats (smith)"));
        assertThat(only.get("sets").intValue()).isEqualTo(3);
        assertThat(only.get("repMin").intValue()).isEqualTo(6);
        assertThat(only.get("repMax").intValue()).isEqualTo(10);
        assertThat(only.get("restSeconds").intValue()).isEqualTo(120);
    }

    @Test
    void theRecordShowsWhatWasDoneSinceThePlanWasSetAndTheReviewKnowsIt() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = create(f);
        String kept = session(block, KEPT).get("id").stringValue();
        String push = session(block, "Push").get("id").stringValue();
        SessionLog log = new SessionLog(f);

        // Before the plan was set (20 Nov), and after it.
        log.session(kept, 1, Instant.parse("2026-11-10T07:00:00Z"), List.of(List.of(SessionLog.s("20", 8))));
        JsonNode after = log.session(
                kept,
                1,
                Instant.parse("2026-11-25T07:00:00Z"),
                List.of(List.of(SessionLog.s("20", 8), SessionLog.s("20", 7))));
        JsonNode other = log.session(push, 1, Instant.parse("2026-11-26T07:00:00Z"), List.of());

        JsonNode record = api.body(api.get("/api/v1/session-templates/" + kept + "/record", f.user.accessToken()));
        assertThat(record.get("name").stringValue()).isEqualTo(KEPT);
        assertThat(record.get("plan").get("setBy").stringValue()).isEqualTo("A made-up physio");
        assertThat(record.get("since").stringValue()).isEqualTo("2026-11-20");
        assertThat(record.get("planned")).hasSize(1);
        assertThat(record.get("sessions")).hasSize(1);
        assertThat(record.get("sessions").get(0).get("occurredOn").stringValue())
                .isEqualTo("2026-11-25");
        assertThat(api.get("/api/v1/session-templates/" + push + "/record", f.user.accessToken()))
                .hasStatus(HttpStatus.NOT_FOUND);

        // The session review is told, and the job says so; another session isn't.
        UUID fromPlan = UUID.fromString(after.get("id").stringValue());
        assertThat(workouts.fromClinicianPlan(f.user.id(), fromPlan)).isTrue();
        assertThat(workouts.fromClinicianPlan(
                        f.user.id(), UUID.fromString(other.get("id").stringValue())))
                .isFalse();
        LocalDate today = LocalDate.of(2026, 12, 2);
        assertThat(CoachJob.sessionReview(fromPlan, today, "Therapy", "", true).userMessage())
                .contains("<clinician_plan>");
        assertThat(CoachJob.sessionReview(fromPlan, today, "Therapy", "", false).userMessage())
                .doesNotContain("<clinician_plan>");
    }

    private JsonNode create(TrainingFixture f) {
        MvcTestResult result = api.post("/api/v1/blocks", f.user.accessToken(), request(f));
        assertThat(result).hasStatus(HttpStatus.CREATED);
        return api.body(result);
    }

    /** The fixture's block, with Lower/Core set by a made-up clinician. */
    private static Map<String, Object> request(TrainingFixture f) {
        Map<String, Object> request = new LinkedHashMap<>(f.blockRequest("Block 1"));
        List<Map<String, Object>> sessions = new ArrayList<>();
        for (Object s : (List<?>) request.get("sessions")) {
            sessions.add(new LinkedHashMap<>((Map<String, Object>) s));
        }
        request.put("sessions", sessions);
        sessionInput(request, KEPT)
                .put(
                        "clinicianPlan",
                        Map.of("setBy", "A made-up physio", "setOn", "2026-11-20", "reviewOn", "2026-12-18"));
        return request;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> sessionInput(Map<String, Object> request, String name) {
        return ((List<Map<String, Object>>) request.get("sessions"))
                .stream().filter(s -> s.get("name").equals(name)).findFirst().orElseThrow();
    }

    private static JsonNode session(JsonNode block, String name) {
        for (JsonNode s : block.get("sessions")) {
            if (s.get("name").stringValue().equals(name)) {
                return s;
            }
        }
        throw new AssertionError("no session " + name);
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
