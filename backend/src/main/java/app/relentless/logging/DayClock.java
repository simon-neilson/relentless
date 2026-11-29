package app.relentless.logging;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Day arithmetic in the user's timezone (SPEC §5.1). */
final class DayClock {

    private DayClock() {}

    /**
     * The day an entry made now belongs to by default: after midnight but before the cut-off hour,
     * it's still the previous day.
     */
    static LocalDate currentDay(Instant now, ZoneId zone, int cutoffHour) {
        ZonedDateTime local = now.atZone(zone);
        return local.getHour() < cutoffHour ? local.toLocalDate().minusDays(1) : local.toLocalDate();
    }

    /** When an open day closes on its own: the cut-off hour on the next day. */
    static Instant autoCloseAt(LocalDate day, ZoneId zone, int cutoffHour) {
        return day.plusDays(1).atTime(LocalTime.of(cutoffHour, 0)).atZone(zone).toInstant();
    }

    /** The moment for a day and a local time, or null without a time. */
    static Instant at(LocalDate day, LocalTime time, ZoneId zone) {
        return time == null ? null : day.atTime(time).atZone(zone).toInstant();
    }

    /** The local time of a moment, to the minute, or null. */
    static LocalTime localTime(Instant at, ZoneId zone) {
        return at == null ? null : at.atZone(zone).toLocalTime().withSecond(0).withNano(0);
    }

    /** A meal slot from the time of day, when the user didn't say (FR-FOOD-07). */
    static MealSlot mealSlotAt(LocalTime time) {
        int minutes = time.getHour() * 60 + time.getMinute();
        if (minutes >= 4 * 60 && minutes < 10 * 60 + 30) {
            return MealSlot.BREAKFAST;
        }
        if (minutes >= 11 * 60 + 30 && minutes < 14 * 60 + 30) {
            return MealSlot.LUNCH;
        }
        if (minutes >= 17 * 60 + 30 && minutes < 21 * 60 + 30) {
            return MealSlot.DINNER;
        }
        return MealSlot.SNACK;
    }
}
