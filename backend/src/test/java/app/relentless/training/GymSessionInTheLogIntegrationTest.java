package app.relentless.training;

import static app.relentless.training.LiveSessionIntegrationTest.PUSH_WEEK_1;
import static app.relentless.training.LiveSessionIntegrationTest.PUSH_WEEK_2;
import static org.assertj.core.api.Assertions.assertThat;

import app.relentless.support.IntegrationTest;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import tools.jackson.databind.JsonNode;

/**
 * A gym session's activity entry is a log entry like any other (FR-TRN-14): changing its date or
 * time in the Log moves the session, and deleting it deletes the session until it's restored.
 */
class GymSessionInTheLogIntegrationTest extends IntegrationTest {

    @Test
    void changingTheEntrysDateMovesTheSessionItsSetsAndWhatComesBefore() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        SessionLog log = new SessionLog(f);
        // Both logged on the same day by mistake; 7 am UTC is 6 pm in Sydney.
        JsonNode first = log.session(push, 1, Instant.parse("2026-11-20T07:00:00Z"), PUSH_WEEK_1);
        JsonNode second = log.session(push, 2, Instant.parse("2026-11-20T08:30:00Z"), PUSH_WEEK_2);
        assertThat(second.get("previousSessionId").stringValue())
                .isEqualTo(first.get("id").stringValue());

        Instant setAtBefore = firstSetAt(first.get("id").stringValue());

        // The first one was really on 10 Nov.
        String entry = first.get("summary").get("activityEntryId").stringValue();
        assertThat(api.patch("/api/v1/entries/" + entry, f.user.accessToken(), Map.of("occurredOn", "2026-11-10")))
                .hasStatus(HttpStatus.OK);

        JsonNode moved = workout(f, first.get("id").stringValue());
        assertThat(moved.get("occurredOn").stringValue()).isEqualTo("2026-11-10");
        assertThat(moved.get("startedAt").stringValue()).isEqualTo("2026-11-10T07:00:00Z");
        assertThat(moved.get("endedAt").stringValue()).isEqualTo("2026-11-10T07:58:00Z");
        // Its sets moved the same ten days.
        assertThat(firstSetAt(first.get("id").stringValue())).isEqualTo(setAtBefore.minus(Duration.ofDays(10)));
        assertThat(workout(f, second.get("id").stringValue())
                        .get("previousSessionId")
                        .stringValue())
                .isEqualTo(first.get("id").stringValue());

        // Now move it after the second: the second has no previous session any more.
        assertThat(api.patch(
                        "/api/v1/entries/" + entry,
                        f.user.accessToken(),
                        Map.of("occurredOn", "2026-11-22", "time", "07:15:00")))
                .hasStatus(HttpStatus.OK);
        moved = workout(f, first.get("id").stringValue());
        assertThat(moved.get("occurredOn").stringValue()).isEqualTo("2026-11-22");
        assertThat(moved.get("startedAt").stringValue()).isEqualTo("2026-11-21T20:15:00Z");
        assertThat(moved.get("previousSessionId").stringValue())
                .isEqualTo(second.get("id").stringValue());
        assertThat(workout(f, second.get("id").stringValue())
                        .get("previousSessionId")
                        .isNull())
                .isTrue();
    }

    @Test
    void deletingTheEntryDeletesTheSessionAndRestoringItBringsItBack() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        JsonNode done = new SessionLog(f).session(push, 1, Instant.parse("2026-11-20T07:00:00Z"), PUSH_WEEK_1);
        String id = done.get("id").stringValue();
        String entry = done.get("summary").get("activityEntryId").stringValue();

        JsonNode deleted = api.body(api.delete("/api/v1/entries/" + entry, f.user.accessToken(), null));
        assertThat(api.get("/api/v1/workouts/" + id, f.user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        // The copy kept aside is encrypted with the person's key (SPEC FR-KEY-01).
        for (Object stored : ownerJdbc()
                .queryForMap(
                        "select session, exercises, sets from app.workout_session_removed where session_id = ?::uuid",
                        id)
                .values()) {
            assertThat(((byte[]) stored)[0]).isIn((byte) 1, (byte) 2);
        }

        assertThat(api.post("/api/v1/entries/" + entry + "/restore", f.user.accessToken(), null))
                .hasStatus(HttpStatus.OK);
        JsonNode back = workout(f, id);
        assertThat(back.get("setsDone").intValue())
                .isEqualTo(done.get("setsDone").intValue());
        assertThat(back.get("volume").decimalValue())
                .isEqualByComparingTo(done.get("volume").decimalValue());
        assertThat(back.get("occurredOn").stringValue()).isEqualTo("2026-11-20");

        // Undoing the delete does the same.
        deleted = api.body(api.delete("/api/v1/entries/" + entry, f.user.accessToken(), null));
        assertThat(api.get("/api/v1/workouts/" + id, f.user.accessToken())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(api.post(
                        "/api/v1/changesets/" + deleted.get("changesetId").stringValue() + "/undo",
                        f.user.accessToken(),
                        null))
                .hasStatus(HttpStatus.OK);
        assertThat(workout(f, id).get("setsDone").intValue())
                .isEqualTo(done.get("setsDone").intValue());
    }

    @Test
    void changingTheSessionsTimeInTrainMovesItsEntry() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 4").get("sessions").get(0).get("id").stringValue();
        JsonNode done = new SessionLog(f).session(push, 1, Instant.parse("2026-11-20T07:00:00Z"), PUSH_WEEK_1);

        assertThat(api.patch(
                        "/api/v1/workouts/" + done.get("id").stringValue(),
                        f.user.accessToken(),
                        Map.of("startedAt", "2026-11-12T07:00:00Z", "endedAt", "2026-11-12T08:00:00Z")))
                .hasStatus(HttpStatus.OK);

        JsonNode entry = api.body(api.get(
                "/api/v1/entries/" + done.get("summary").get("activityEntryId").stringValue(), f.user.accessToken()));
        assertThat(entry.get("occurredOn").stringValue()).isEqualTo("2026-11-12");
        assertThat(entry.get("time").stringValue()).isEqualTo("18:00:00");
        assertThat(entry.get("activity").get("durationMin").intValue()).isEqualTo(60);
    }

    @Test
    void aSessionsNameFiguresAndSetsAreStoredEncrypted() {
        TrainingFixture f = TrainingFixture.library(api);
        String push = f.createBlock("Block 5").get("sessions").get(0).get("id").stringValue();
        JsonNode done = new SessionLog(f).session(push, 1, Instant.parse("2026-11-20T07:00:00Z"), PUSH_WEEK_1);
        String id = done.get("id").stringValue();

        Map<String, Object> session =
                ownerJdbc().queryForMap("select name, volume from app.workout_session where id = ?::uuid", id);
        Map<String, Object> exercise = ownerJdbc()
                .queryForList("select rep_min from app.workout_exercise where session_id = ?::uuid", id)
                .getFirst();
        Map<String, Object> set = ownerJdbc()
                .queryForList("select reps, load_counted from app.set_entry where session_id = ?::uuid", id)
                .getFirst();
        // And so is the program it followed, the exercises and the records it set.
        Map<String, Object> program = ownerJdbc().queryForList("""
                        select b.name as block, b.weeks, t.name as template, x.sets, x.rep_max
                        from app.block b join app.session_template t on t.block_id = b.id
                        join app.template_exercise x on x.session_template_id = t.id
                        where t.id = ?::uuid
                        """, push).getFirst();
        Map<String, Object> library = ownerJdbc()
                .queryForList(
                        "select name, weight_step, default_rest_s from app.exercise where user_id = ?", f.user.id())
                .getFirst();
        List<Object> records = ownerJdbc()
                .queryForList("select value from app.personal_record where session_id = ?::uuid", Object.class, id);
        List<Object> all = new java.util.ArrayList<>(List.of(
                session.get("name"),
                session.get("volume"),
                exercise.get("rep_min"),
                set.get("reps"),
                set.get("load_counted")));
        all.addAll(program.values());
        all.addAll(library.values());
        all.addAll(records);
        for (Object stored : all) {
            assertThat(((byte[]) stored)[0]).isIn((byte) 1, (byte) 2);
        }
        assertThat(workout(f, id).get("name").stringValue())
                .isEqualTo(done.get("name").stringValue());
    }

    private static Instant firstSetAt(String sessionId) {
        return ownerJdbc()
                .queryForObject(
                        "select min(completed_at) from app.set_entry where session_id = ?::uuid",
                        java.sql.Timestamp.class,
                        sessionId)
                .toInstant();
    }

    private JsonNode workout(TrainingFixture f, String id) {
        return api.body(api.get("/api/v1/workouts/" + id, f.user.accessToken()));
    }
}
