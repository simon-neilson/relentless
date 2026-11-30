package app.relentless.goals;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * The days a habit goal was ticked (FR-GOAL-07). Callers bind the user for row-level security
 * first, inside a transaction.
 */
@Component
class HabitTicks {

    private final JdbcTemplate jdbc;

    HabitTicks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The days ticked between the dates, both included, in order. */
    List<LocalDate> between(UUID userId, UUID targetId, LocalDate from, LocalDate to) {
        return jdbc.queryForList(
                        """
                        select occurred_on from habit_tick
                        where user_id = ? and target_id = ? and occurred_on between ? and ?
                        order by occurred_on
                        """,
                        Date.class,
                        userId,
                        targetId,
                        Date.valueOf(from),
                        Date.valueOf(to))
                .stream()
                .map(Date::toLocalDate)
                .toList();
    }

    /** Ticks the day. Ticking it again changes nothing. */
    void tick(UUID userId, UUID targetId, LocalDate date) {
        jdbc.update(
                """
                insert into habit_tick (id, user_id, target_id, occurred_on) values (?, ?, ?, ?)
                on conflict (target_id, occurred_on) do nothing
                """,
                UUID.randomUUID(),
                userId,
                targetId,
                Date.valueOf(date));
    }

    /** Unticks the day. */
    void untick(UUID userId, UUID targetId, LocalDate date) {
        jdbc.update(
                "delete from habit_tick where user_id = ? and target_id = ? and occurred_on = ?",
                userId,
                targetId,
                Date.valueOf(date));
    }

    /** Every tick, for the data export. */
    List<ExportedTick> all(UUID userId) {
        return jdbc.query(
                "select target_id, occurred_on from habit_tick where user_id = ? order by target_id, occurred_on",
                (rs, i) -> new ExportedTick(
                        rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate()),
                userId);
    }

    record ExportedTick(UUID goalId, LocalDate date) {}
}
