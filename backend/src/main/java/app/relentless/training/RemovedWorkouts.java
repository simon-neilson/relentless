package app.relentless.training;

import app.relentless.common.crypto.SealedValues;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Keeps a gym session deleted from the Log, so restoring its activity entry, or undoing the
 * delete, brings it back (FR-HIST-02). The session, its exercises and its sets are kept as the
 * tables stored them, as JSON encrypted with the person's key (SPEC FR-KEY-01); its records are
 * worked out again once it's back. Called inside a transaction bound to the user.
 */
@Component
class RemovedWorkouts {

    static final String SESSION = "workout_session_removed.session";
    static final String EXERCISES = "workout_session_removed.exercises";
    static final String SETS = "workout_session_removed.sets";

    private final JdbcTemplate jdbc;
    private final SealedValues sealed;

    RemovedWorkouts(JdbcTemplate jdbc, SealedValues sealed) {
        this.jdbc = jdbc;
        this.sealed = sealed;
    }

    /** Copies the session, its exercises and sets aside. The caller then deletes the session. */
    void keep(UUID userId, UUID sessionId) {
        List<Map<String, Object>> found = jdbc.queryForList("""
                select s.activity_entry_id, to_jsonb(s)::text as session,
                       coalesce((select jsonb_agg(to_jsonb(x)) from workout_exercise x where x.session_id = s.id),
                                '[]')::text as exercises,
                       coalesce((select jsonb_agg(to_jsonb(x)) from set_entry x where x.session_id = s.id),
                                '[]')::text as sets
                from workout_session s
                where s.id = ? and s.user_id = ? and s.activity_entry_id is not null
                """, sessionId, userId);
        if (found.isEmpty()) {
            return;
        }
        Map<String, Object> row = found.getFirst();
        jdbc.update(
                """
                insert into workout_session_removed (session_id, user_id, activity_entry_id, session, exercises, sets)
                values (?, ?, ?, ?, ?, ?)
                on conflict (session_id) do nothing
                """,
                sessionId,
                userId,
                row.get("activity_entry_id"),
                sealed.seal(userId, SESSION, (String) row.get("session")),
                sealed.seal(userId, EXERCISES, (String) row.get("exercises")),
                sealed.seal(userId, SETS, (String) row.get("sets")));
    }

    /**
     * Puts back the session kept for an activity entry, if any, and forgets the copy. Links to a
     * block, template or previous session that has gone since are left empty.
     *
     * @return the session's id
     */
    Optional<UUID> restore(UUID userId, UUID activityEntryId) {
        List<Map<String, Object>> kept = jdbc.queryForList("""
                select session_id, session, exercises, sets from workout_session_removed
                where user_id = ? and activity_entry_id = ?
                """, userId, activityEntryId);
        if (kept.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> row = kept.getFirst();
        UUID sessionId = (UUID) row.get("session_id");
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from workout_session where id = ?)", Boolean.class, sessionId))) {
            forget(sessionId);
            return Optional.of(sessionId);
        }
        String session = sealed.text(userId, SESSION, row.get("session"));
        String exercises = sealed.text(userId, EXERCISES, row.get("exercises"));
        String sets = sealed.text(userId, SETS, row.get("sets"));
        jdbc.update("""
                insert into workout_session
                select (jsonb_populate_record(null::workout_session, r.session || jsonb_build_object(
                    'previous_session_id', null,
                    'block_id', case when exists (select 1 from block b where b.id = (r.session ->> 'block_id')::uuid)
                                     then r.session -> 'block_id' else 'null'::jsonb end,
                    'session_template_id', case when exists (select 1 from session_template t
                                                              where t.id = (r.session ->> 'session_template_id')::uuid)
                                                then r.session -> 'session_template_id' else 'null'::jsonb end))).*
                from (select ?::jsonb as session) r
                """, session);
        jdbc.update("""
                insert into workout_exercise
                select (jsonb_populate_record(null::workout_exercise, x || jsonb_build_object(
                    'template_exercise_id', case when exists (select 1 from template_exercise t
                                                              where t.id = (x ->> 'template_exercise_id')::uuid)
                                                then x -> 'template_exercise_id' else 'null'::jsonb end))).*
                from jsonb_array_elements(?::jsonb) x
                """, exercises);
        jdbc.update("""
                insert into set_entry
                select (jsonb_populate_record(null::set_entry, x || jsonb_build_object(
                    'template_exercise_id', case when exists (select 1 from template_exercise t
                                                              where t.id = (x ->> 'template_exercise_id')::uuid)
                                                then x -> 'template_exercise_id' else 'null'::jsonb end))).*
                from jsonb_array_elements(?::jsonb) x
                """, sets);
        forget(sessionId);
        return Optional.of(sessionId);
    }

    private void forget(UUID sessionId) {
        jdbc.update("delete from workout_session_removed where session_id = ?", sessionId);
    }
}
