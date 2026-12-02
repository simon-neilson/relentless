package app.relentless.stats.source;

import app.relentless.sessions.SessionCatalog;
import app.relentless.sessions.SessionRegistry;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The stats service's read model of logged entries: daily totals and measurement readings. {@link
 * EntryTables} reads them from the entries model's tables (M4).
 *
 * <p>Implementations run inside the caller's transaction, which is already bound to the user for
 * row-level security.
 */
public interface DailyEntries {

    /** One record per date in the range that has entries or a stored status, in date order. */
    List<DayRecord> days(UUID userId, LocalDate from, LocalDate to);

    /** The readings of one measurement type (by key, such as {@code weight}) in the range, in date order. */
    List<MeasurementReading> measurements(UUID userId, String typeKey, LocalDate from, LocalDate to);

    /** The earliest date with any entry or measurement, or empty when there's nothing yet. */
    Optional<LocalDate> earliestDate(UUID userId);

    /** The unit of a measurement type, such as {@code kg}, or empty when there's no such type. */
    Optional<String> measurementUnit(UUID userId, String typeKey);

    /** The day's food and activity entries one by one, for the energy breakdowns (FR-TRD-08). */
    default DayItems items(UUID userId, LocalDate date) {
        return DayItems.NONE;
    }

    /**
     * The days in the range that have the devices' steps hour by hour, with the sleep around them,
     * for the movement measures (FR-ACT-06). {@code zone} places the sleep in the day.
     */
    default List<HourlySteps> hourlySteps(UUID userId, LocalDate from, LocalDate to, ZoneId zone) {
        return List.of();
    }

    /**
     * The figures connected sources brought for the person's session types in the range (FR-SRC-04),
     * in date order and, within a day, in the order they were read.
     */
    default List<RecordedTotal> recordedTotals(UUID userId, LocalDate from, LocalDate to) {
        return List.of();
    }

    /**
     * The person's session categories and types (FR-TRN-39), which say what each entry is. The
     * starters as they'd be copied, unless the implementation reads the person's own.
     */
    default SessionRegistry sessionRegistry(UUID userId) {
        return SessionRegistry.of(SessionCatalog.starter());
    }
}
