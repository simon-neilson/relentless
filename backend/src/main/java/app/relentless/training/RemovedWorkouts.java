package app.relentless.training;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Keeps a gym session deleted from the Log, so restoring its activity entry, or undoing the
 * delete, brings it back (FR-HIST-02). The session, its exercises and its sets are kept as the
 * tables stored them; its records are worked out again once it's back.
 */
@Component
class RemovedWorkouts {

    private final JdbcTemplate jdbc;

    RemovedWorkouts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Copies the session, its exercises and sets aside. The caller then deletes the session. */
    void keep(UUID userId, UUID sessionId) {
        jdbc.update("""
                insert into workout_session_removed (session_id, user_id, activity_entry_id, session, exercises, sets)
                select s.id, s.user_id, s.activity_entry_id, to_jsonb(s),
                       coalesce((select jsonb_agg(to_jsonb(x)) from workout_exercise x where x.session_id = s.id), '[]'),
                       coalesce((select jsonb_agg(to_jsonb(x)) from set_entry x where x.session_id = s.id), '[]')
                from workout_session s
                where s.id = ? and s.user_id = ? and s.activity_entry_id is not null
                on conflict (session_id) do nothing
                """, sessionId, userId);
    }

    /**
     * Puts back the session kept for an activity entry, if any, and forgets the copy. Links to a
     * block, template or previous session that has gone since are left empty.
     *
     * @return the session's id
     */
    Optional<UUID> restore(UUID userId, UUID activityEntryId) {
        List<UUID> kept = jdbc.queryForList(
                "select session_id from workout_session_removed where user_id = ? and activity_entry_id = ?",
                UUID.class,
                userId,
                activityEntryId);
        if (kept.isEmpty()) {
            return Optional.empty();
        }
        UUID sessionId = kept.getFirst();
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from workout_session where id = ?)", Boolean.class, sessionId))) {
            forget(sessionId);
            return Optional.of(sessionId);
        }
        jdbc.update("""
                insert into workout_session
                select (jsonb_populate_record(null::workout_session, r.session || jsonb_build_object(
                    'previous_session_id', null,
                    'block_id', case when exists (select 1 from block b where b.id = (r.session ->> 'block_id')::uuid)
                                     then r.session -> 'block_id' else 'null'::jsonb end,
                    'session_template_id', case when exists (select 1 from session_template t
                                                              where t.id = (r.session ->> 'session_template_id')::uuid)
                                                then r.session -> 'session_template_id' else 'null'::jsonb end))).*
                from workout_session_removed r
                where r.session_id = ?
                """, sessionId);
        jdbc.update("""
                insert into workout_exercise
                select (jsonb_populate_record(null::workout_exercise, x || jsonb_build_object(
                    'template_exercise_id', case when exists (select 1 from template_exercise t
                                                              where t.id = (x ->> 'template_exercise_id')::uuid)
                                                then x -> 'template_exercise_id' else 'null'::jsonb end))).*
                from workout_session_removed r, jsonb_array_elements(r.exercises) x
                where r.session_id = ?
                """, sessionId);
        jdbc.update("""
                insert into set_entry
                select (jsonb_populate_record(null::set_entry, x || jsonb_build_object(
                    'template_exercise_id', case when exists (select 1 from template_exercise t
                                                              where t.id = (x ->> 'template_exercise_id')::uuid)
                                                then x -> 'template_exercise_id' else 'null'::jsonb end))).*
                from workout_session_removed r, jsonb_array_elements(r.sets) x
                where r.session_id = ?
                """, sessionId);
        forget(sessionId);
        return Optional.of(sessionId);
    }

    private void forget(UUID sessionId) {
        jdbc.update("delete from workout_session_removed where session_id = ?", sessionId);
    }
}
