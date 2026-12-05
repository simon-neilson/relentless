package app.relentless.training;

import app.relentless.history.ChangeOrigin;
import app.relentless.history.EntityChangedEvent;
import app.relentless.logging.EntryService;
import app.relentless.logging.EntrySource;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * A gym session's activity entry (FR-TRN-14) is a log entry like any other, so it can be changed
 * from the Log: edited, deleted, restored, undone or put back. This keeps the session in step.
 * A new date or time moves the session; deleting the entry deletes the session, kept so that
 * restoring the entry brings it back. Changes Train makes itself are left alone.
 */
@Component
class WorkoutEntrySync {

    private final WorkoutLogChanges workouts;

    WorkoutEntrySync(WorkoutLogChanges workouts) {
        this.workouts = workouts;
    }

    @EventListener
    void on(EntityChangedEvent event) {
        if (!EntryService.ACTIVITY.equals(event.entityType()) || event.origin() == ChangeOrigin.WORKOUT) {
            return;
        }
        JsonNode state = event.after() != null ? event.after() : event.before();
        if (state == null
                || !EntrySource.WORKOUT.name().equals(state.path("source").asString(null))) {
            return;
        }
        boolean was = live(event.before());
        boolean is = live(event.after());
        if (was && !is) {
            workouts.removedFromLog(event.userId(), event.entityId());
        } else if (!was && is) {
            workouts.restoredToLog(event.userId(), event.entityId());
        } else if (is) {
            Duration shift = shift(event.before(), event.after());
            if (!shift.isZero()) {
                workouts.movedInLog(event.userId(), event.entityId(), shift);
            }
        }
    }

    private static boolean live(JsonNode state) {
        if (state == null || state.isNull()) {
            return false;
        }
        JsonNode deleted = state.path("deletedAt");
        return deleted.isMissingNode() || deleted.isNull();
    }

    /** How far the entry moved: by its time, or by whole days when either side has no time. */
    static Duration shift(JsonNode before, JsonNode after) {
        Instant from = instant(before.path("occurredAt"));
        Instant to = instant(after.path("occurredAt"));
        if (from != null && to != null) {
            return Duration.between(from, to);
        }
        LocalDate fromDay = day(before);
        LocalDate toDay = day(after);
        if (fromDay == null || toDay == null) {
            return Duration.ZERO;
        }
        return Duration.ofDays(ChronoUnit.DAYS.between(fromDay, toDay));
    }

    private static Instant instant(JsonNode node) {
        if (node.isString()) {
            return Instant.parse(node.asString());
        }
        if (node.isNumber()) {
            BigDecimal seconds = node.decimalValue();
            return Instant.ofEpochSecond(
                    seconds.longValue(),
                    seconds.remainder(BigDecimal.ONE).movePointRight(9).longValue());
        }
        return null;
    }

    private static LocalDate day(JsonNode state) {
        JsonNode day = state.path("occurredOn");
        return day.isString() ? LocalDate.parse(day.asString()) : null;
    }
}
