package app.relentless.engine;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * Days and closing (SPEC §5.1). A day is a calendar date in the user's timezone. Entries logged
 * after midnight but before {@code day.cutoffHour} belong to the previous day, and an open day closes
 * by itself once the cut-off hour passes the next day.
 */
public final class DayRules {

    private DayRules() {}

    /** The day an entry logged at this local time belongs to. */
    public static LocalDate dayOf(LocalDateTime localTime, int cutoffHour) {
        LocalDate date = localTime.toLocalDate();
        return localTime.getHour() < cutoffHour ? date.minusDays(1) : date;
    }

    /** The day an entry logged at this instant belongs to, in the user's timezone at the time. */
    public static LocalDate dayOf(Instant at, ZoneId zone, int cutoffHour) {
        return dayOf(LocalDateTime.ofInstant(at, zone), cutoffHour);
    }

    /** Today, by the same rule: before the cut-off hour it's still yesterday. */
    public static LocalDate today(Instant now, ZoneId zone, int cutoffHour) {
        return dayOf(now, zone, cutoffHour);
    }

    /**
     * When an open day closes by itself: the cut-off hour on the next day. On a daylight-saving
     * change the time moves forward past the gap, as {@link ZonedDateTime} does.
     */
    public static Instant autoCloseAt(LocalDate day, ZoneId zone, int cutoffHour) {
        return ZonedDateTime.of(day.plusDays(1), LocalTime.of(cutoffHour, 0), zone)
                .toInstant();
    }

    /**
     * The status in effect now.
     *
     * <ul>
     *   <li>A day the user closed stays closed, even with nothing logged (a fasting day).
     *   <li>A reconstructed day stays reconstructed.
     *   <li>Otherwise, once the auto-close time passes, a day with entries is closed and a day without
     *       is unlogged. Before then it's open.
     * </ul>
     *
     * @param stored the stored status, or null when the day has no record of its own
     */
    public static DayStatus effectiveStatus(
            LocalDate day, DayStatus stored, boolean hasEntries, Instant now, ZoneId zone, int cutoffHour) {
        if (stored == DayStatus.CLOSED || stored == DayStatus.RECONSTRUCTED) {
            return stored;
        }
        if (now.isBefore(autoCloseAt(day, zone, cutoffHour))) {
            return DayStatus.OPEN;
        }
        return hasEntries ? DayStatus.CLOSED : DayStatus.UNLOGGED;
    }
}
