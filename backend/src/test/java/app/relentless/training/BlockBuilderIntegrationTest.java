package app.relentless.training;

import static app.relentless.training.TrainingTestSupport.strings;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/** Blocks of sessions × weeks, with 1 to 6 sets per exercise (FR-TRN-04 to FR-TRN-06, FR-TRN-21). */
class BlockBuilderIntegrationTest extends IntegrationTest {

    private static final String BLOCKS = "/api/v1/blocks";

    @Test
    void aBlockIsSessionsOfOrderedExercisesForANumberOfWeeks() {
        TrainingFixture f = TrainingFixture.library(api);

        JsonNode block = f.createBlock("Block 4");

        assertThat(block.get("weeks").intValue()).isEqualTo(4);
        assertThat(block.get("status").stringValue()).isEqualTo("ACTIVE");
        assertThat(block.get("startDate").isNull()).isFalse();
        assertThat(strings(block.get("sessions"), "name"))
                .containsExactly("Push", "Pull", "Legs", "Upper", "Lower/Core");
        JsonNode push = block.get("sessions").get(0).get("exercises");
        assertThat(strings(push, "exerciseName"))
                .containsExactly(
                        "Unilateral Bench Machine",
                        "Incline smith press",
                        "Cable flies flat",
                        "OH tricep cable extensions",
                        "Cable tricep pulldowns");
        assertThat(push.valueStream().mapToInt(e -> e.get("sets").intValue()).sum())
                .isEqualTo(18);
        JsonNode flies = push.get(2);
        assertThat(flies.get("repMin").intValue()).isEqualTo(8);
        assertThat(flies.get("repMax").intValue()).isEqualTo(12);
        assertThat(flies.get("restSeconds").intValue()).isEqualTo(60);
        assertThat(flies.get("restIsDefault").booleanValue()).isFalse();
        assertThat(flies.get("weightStep").decimalValue()).isEqualByComparingTo("3.5");
        // With no rest of its own, a template exercise rests for the exercise's default.
        JsonNode row = block.get("sessions").get(1).get("exercises").get(0);
        assertThat(row.get("restSeconds").intValue()).isEqualTo(90);
        assertThat(row.get("restIsDefault").booleanValue()).isTrue();
    }

    @Test
    void setsRunFromOneToSixAndRepRangesRunUpwards() {
        TrainingFixture f = TrainingFixture.library(api);
        // Six is the most for weight and reps (D19); exercises recording other things may have more.
        assertThat(api.post(BLOCKS, f.user.accessToken(), withFirstExercise(f, "sets", 7)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(api.post(BLOCKS, f.user.accessToken(), withFirstExercise(f, "sets", 0)))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(api.post(BLOCKS, f.user.accessToken(), withFirstExercise(f, "repMin", 13)))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(api.post(
                        BLOCKS, f.user.accessToken(), Map.of("name", "Too long", "weeks", 13, "sessions", List.of())))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void editingKeepsTheIdsSentAndRemovesWhatsLeftOut() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode block = f.createBlock("Block 4");
        JsonNode push = block.get("sessions").get(0);
        String benchId = push.get("exercises").get(0).get("id").stringValue();

        Map<String, Object> bench = new HashMap<>();
        bench.put("id", benchId);
        bench.put("exerciseId", f.id("Unilateral Bench Machine"));
        bench.put("sets", 5);
        bench.put("repMin", 6);
        bench.put("repMax", 10);
        bench.put("supersetWithNext", true);
        bench.put("restAfter", false);
        Map<String, Object> flies =
                Map.of("exerciseId", f.id("Cable flies flat"), "sets", 3, "repMin", 8, "repMax", 12);
        JsonNode edited = api.body(api.put(
                BLOCKS + "/" + block.get("id").stringValue(),
                f.user.accessToken(),
                Map.of(
                        "name",
                        "Block 4b",
                        "weeks",
                        5,
                        "sessions",
                        List.of(Map.of(
                                "id",
                                push.get("id").stringValue(),
                                "name",
                                "Push",
                                "exercises",
                                List.of(flies, bench))))));

        assertThat(edited.get("name").stringValue()).isEqualTo("Block 4b");
        assertThat(edited.get("weeks").intValue()).isEqualTo(5);
        assertThat(edited.get("sessions")).hasSize(1);
        assertThat(edited.get("sessions").get(0).get("id").stringValue())
                .isEqualTo(push.get("id").stringValue());
        JsonNode items = edited.get("sessions").get(0).get("exercises");
        assertThat(strings(items, "exerciseName")).containsExactly("Cable flies flat", "Unilateral Bench Machine");
        assertThat(items.get(1).get("id").stringValue()).isEqualTo(benchId);
        assertThat(items.get(1).get("sets").intValue()).isEqualTo(5);
        assertThat(items.get(1).get("supersetWithNext").booleanValue()).isTrue();
        assertThat(items.get(1).get("restSeconds").intValue()).isEqualTo(90);
        // "Rest after each set" is kept, and on when left out (FR-TRN-05).
        assertThat(items.get(1).get("restAfter").booleanValue()).isFalse();
        assertThat(items.get(0).get("restAfter").booleanValue()).isTrue();
    }

    @Test
    void theNextBlockStartsAsACopyOfTheLastAndActivatingItCompletesTheCurrentOne() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode current = f.createBlock("Block 4");
        String currentId = current.get("id").stringValue();

        JsonNode copy =
                api.body(api.post(BLOCKS + "/" + currentId + "/copy", f.user.accessToken(), Map.of("name", "Block 5")));

        assertThat(copy.get("status").stringValue()).isEqualTo("PLANNED");
        assertThat(copy.get("copiedFromBlockId").stringValue()).isEqualTo(currentId);
        assertThat(copy.get("startDate").isNull()).isTrue();
        assertThat(strings(copy.get("sessions"), "name"))
                .containsExactly("Push", "Pull", "Legs", "Upper", "Lower/Core");
        assertThat(copy.get("sessions").get(0).get("id").stringValue())
                .isNotEqualTo(current.get("sessions").get(0).get("id").stringValue());
        assertThat(strings(copy.get("sessions").get(0).get("exercises"), "exerciseName"))
                .isEqualTo(strings(current.get("sessions").get(0).get("exercises"), "exerciseName"));

        JsonNode started = api.body(
                api.post(BLOCKS + "/" + copy.get("id").stringValue() + "/activate", f.user.accessToken(), null));

        assertThat(started.get("status").stringValue()).isEqualTo("ACTIVE");
        JsonNode previous = api.body(api.get(BLOCKS + "/" + currentId, f.user.accessToken()));
        assertThat(previous.get("status").stringValue()).isEqualTo("COMPLETED");
        assertThat(previous.get("endedAt").isNull()).isFalse();
        assertThat(strings(api.body(api.get(BLOCKS, f.user.accessToken())).get("blocks"), "name"))
                .containsExactly("Block 5", "Block 4");
    }

    @Test
    void aSavedCopyRecordsItsOriginalAndCanStartNowEndingTheRunningBlock() {
        TrainingFixture f = TrainingFixture.library(api);
        JsonNode current = f.createBlock("Block 4");
        String currentId = current.get("id").stringValue();

        // Saved without starting: it waits as planned and the running block carries on.
        Map<String, Object> later = new HashMap<>(f.blockRequest("Block 4 2"));
        later.put("copiedFromBlockId", currentId);
        JsonNode planned = api.body(api.post(BLOCKS, f.user.accessToken(), later));
        assertThat(planned.get("status").stringValue()).isEqualTo("PLANNED");
        assertThat(planned.get("copiedFromBlockId").stringValue()).isEqualTo(currentId);
        assertThat(planned.get("startDate").isNull()).isTrue();

        // Started now: the running block ends and the copy starts today.
        Map<String, Object> now = new HashMap<>(f.blockRequest("Block 4 3"));
        now.put("copiedFromBlockId", currentId);
        now.put("activate", true);
        JsonNode started = api.body(api.post(BLOCKS, f.user.accessToken(), now));
        assertThat(started.get("status").stringValue()).isEqualTo("ACTIVE");
        assertThat(started.get("startDate").isNull()).isFalse();
        assertThat(started.get("copiedFromBlockId").stringValue()).isEqualTo(currentId);
        JsonNode previous = api.body(api.get(BLOCKS + "/" + currentId, f.user.accessToken()));
        assertThat(previous.get("status").stringValue()).isEqualTo("COMPLETED");
        assertThat(api.body(api.get(BLOCKS + "/" + planned.get("id").stringValue(), f.user.accessToken()))
                        .get("status")
                        .stringValue())
                .isEqualTo("PLANNED");
    }

    @Test
    void aCopyCantNameAnotherUsersBlock() {
        TrainingFixture f = TrainingFixture.library(api);
        TrainingFixture other = TrainingFixture.library(api);
        String theirs = other.createBlock("Theirs").get("id").stringValue();

        Map<String, Object> request = new HashMap<>(f.blockRequest("Mine"));
        request.put("copiedFromBlockId", theirs);
        assertThat(api.post(BLOCKS, f.user.accessToken(), request)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void aBlockCanBeEndedEarly() {
        TrainingFixture f = TrainingFixture.library(api);
        String id = f.createBlock("Block 4").get("id").stringValue();

        JsonNode ended = api.body(api.post(BLOCKS + "/" + id + "/end", f.user.accessToken(), null));

        assertThat(ended.get("status").stringValue()).isEqualTo("COMPLETED");
    }

    @Test
    void anExerciseInABlockIsArchivedNotDeletedAndMergingMovesIt() {
        TrainingFixture f = TrainingFixture.library(api);
        f.createBlock("Block 4");
        String flies = f.id("Cable flies flat");

        JsonNode removed = api.body(api.delete("/api/v1/exercises/" + flies, f.user.accessToken(), null));
        assertThat(removed.get("archived").booleanValue()).isTrue();

        String duplicate = TrainingTestSupport.exercise(api, f.user, "Pec deck", "AS_SHOWN", "5")
                .get("id")
                .stringValue();
        JsonNode block =
                api.body(api.get(BLOCKS, f.user.accessToken())).get("blocks").get(0);
        List<Map<String, Object>> exercises = new ArrayList<>();
        exercises.add(Map.of("exerciseId", duplicate, "sets", 3, "repMin", 8, "repMax", 12));
        api.put(
                BLOCKS + "/" + block.get("id").stringValue(),
                f.user.accessToken(),
                Map.of(
                        "name",
                        "Block 4",
                        "weeks",
                        4,
                        "sessions",
                        List.of(Map.of("name", "Push", "exercises", exercises))));
        String keep = TrainingTestSupport.exercise(api, f.user, "Pec fly machine", "AS_SHOWN", "5")
                .get("id")
                .stringValue();

        api.post("/api/v1/exercises/" + duplicate + "/merge", f.user.accessToken(), Map.of("intoId", keep));

        JsonNode after = api.body(api.get(BLOCKS + "/" + block.get("id").stringValue(), f.user.accessToken()));
        assertThat(after.get("sessions")
                        .get(0)
                        .get("exercises")
                        .get(0)
                        .get("exerciseName")
                        .stringValue())
                .isEqualTo("Pec fly machine");
    }

    @Test
    void anotherUsersExercisesCantGoInYourBlock() {
        TrainingFixture f = TrainingFixture.library(api);
        TrainingFixture other = TrainingFixture.library(api);

        assertThat(api.post(BLOCKS, other.user.accessToken(), f.blockRequest("Mine")))
                .hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> withFirstExercise(TrainingFixture f, String field, Object value) {
        Map<String, Object> request = new HashMap<>(f.blockRequest("Block"));
        List<Map<String, Object>> sessions = new ArrayList<>((List<Map<String, Object>>) request.get("sessions"));
        Map<String, Object> push = new HashMap<>(sessions.getFirst());
        List<Map<String, Object>> items = new ArrayList<>((List<Map<String, Object>>) push.get("exercises"));
        Map<String, Object> first = new HashMap<>(items.getFirst());
        first.put(field, value);
        items.set(0, first);
        push.put("exercises", items);
        sessions.set(0, push);
        request.put("sessions", sessions);
        return request;
    }
}
