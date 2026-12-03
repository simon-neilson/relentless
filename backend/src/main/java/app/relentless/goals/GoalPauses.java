package app.relentless.goals;

import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Paused goals (FR-GOAL-22): the day each was paused. Callers bind the user for row-level security
 * first, inside a transaction.
 */
@Component
class GoalPauses {

    private final JdbcTemplate jdbc;

    GoalPauses(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Every paused goal, with the day it was paused. */
    Map<UUID, LocalDate> all(UUID userId) {
        Map<UUID, LocalDate> found = new HashMap<>();
        jdbc.query(
                "select target_id, paused_on from goal_pause where user_id = ?",
                rs -> {
                    found.put(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate());
                },
                userId);
        return found;
    }

    /** Pauses the goal from the day. Pausing it again changes nothing. */
    void pause(UUID userId, UUID goalId, LocalDate on) {
        jdbc.update("""
                insert into goal_pause (target_id, user_id, paused_on) values (?, ?, ?)
                on conflict (target_id) do nothing
                """, goalId, userId, Date.valueOf(on));
    }

    /** Resumes the goal, and gives the day it was paused; empty if it wasn't. */
    Optional<LocalDate> resume(UUID userId, UUID goalId) {
        List<LocalDate> paused = jdbc
                .queryForList(
                        "delete from goal_pause where user_id = ? and target_id = ? returning paused_on",
                        Date.class,
                        userId,
                        goalId)
                .stream()
                .map(Date::toLocalDate)
                .toList();
        return paused.stream().findFirst();
    }
}
