package app.relentless.goals;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.crypto.ValueChecks;
import java.math.BigDecimal;
import java.sql.Date;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Goals' plans and milestones as saved (FR-GOAL-18). Callers bind the user for row-level security
 * first, inside a transaction. The figures are sealed with the person's key (FR-KEY-01).
 */
@Component
class MilestoneStore {

    static final String START_VALUE = "goal_plan.start_value";
    static final String VALUE = "goal_milestone.value";

    private final JdbcTemplate jdbc;
    private final SealedValues sealed;

    MilestoneStore(JdbcTemplate jdbc, SealedValues sealed) {
        this.jdbc = jdbc;
        this.sealed = sealed;
    }

    /**
     * A goal's plan: where its line starts and the milestones on the way, in date order, without the
     * goal's own target.
     */
    record Stored(UUID goalId, Milestones.Point start, List<Milestones.Saved> milestones) {}

    /** Every goal's plan, by goal. */
    Map<UUID, Stored> all(UUID userId) {
        Map<UUID, Milestones.Point> starts = new LinkedHashMap<>();
        jdbc.query(
                "select target_id, start_value, start_on from goal_plan where user_id = ?",
                rs -> {
                    starts.put(
                            rs.getObject(1, UUID.class),
                            new Milestones.Point(
                                    sealed.decimal(userId, START_VALUE, rs.getBytes(2))
                                            .doubleValue(),
                                    rs.getDate(3).toLocalDate()));
                },
                userId);
        Map<UUID, List<Milestones.Saved>> found = new HashMap<>();
        jdbc.query(
                """
                select target_id, value, due_on, planned_on from goal_milestone
                where user_id = ? order by target_id, position
                """,
                rs -> {
                    found.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>())
                            .add(new Milestones.Saved(
                                    sealed.decimal(userId, VALUE, rs.getBytes(2))
                                            .doubleValue(),
                                    rs.getDate(3).toLocalDate(),
                                    rs.getDate(4).toLocalDate()));
                },
                userId);
        Map<UUID, Stored> plans = new LinkedHashMap<>();
        starts.forEach((id, start) -> plans.put(id, new Stored(id, start, found.getOrDefault(id, List.of()))));
        return plans;
    }

    /** One goal's plan, if it has one. */
    Stored get(UUID userId, UUID goalId) {
        return all(userId).get(goalId);
    }

    /** Replaces a goal's plan and milestones. */
    void put(UUID userId, UUID goalId, Milestones.Point start, List<Milestones.Saved> milestones) {
        jdbc.update("""
                insert into goal_plan (target_id, user_id, start_value, start_on) values (?, ?, ?, ?)
                on conflict (target_id) do update
                set start_value = excluded.start_value, start_on = excluded.start_on, updated_at = now()
                """, goalId, userId, figure(userId, START_VALUE, start.value()), Date.valueOf(start.due()));
        jdbc.update("delete from goal_milestone where user_id = ? and target_id = ?", userId, goalId);
        int position = 1;
        for (Milestones.Saved m : milestones) {
            jdbc.update(
                    """
                    insert into goal_milestone (id, user_id, target_id, position, value, due_on, planned_on)
                    values (?, ?, ?, ?, ?, ?, ?)
                    """,
                    UUID.randomUUID(),
                    userId,
                    goalId,
                    position++,
                    figure(userId, VALUE, m.value()),
                    Date.valueOf(m.due()),
                    Date.valueOf(m.plannedOn()));
        }
    }

    /** A figure as its sealed column stores it, at the scale its numeric column had. */
    private byte[] figure(UUID userId, String field, double value) {
        return sealed.seal(
                userId, field, ValueChecks.scaled(BigDecimal.valueOf(value), 4).toPlainString());
    }

    /** Removes a goal's plan and milestones. */
    void clear(UUID userId, UUID goalId) {
        jdbc.update("delete from goal_plan where user_id = ? and target_id = ?", userId, goalId);
    }

    /** Every plan, for the data export. */
    List<Stored> export(UUID userId) {
        return List.copyOf(all(userId).values());
    }
}
