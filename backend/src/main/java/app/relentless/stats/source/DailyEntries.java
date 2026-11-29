package app.relentless.stats.source;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The stats service's read model of logged entries. The entries model (M4) implements it; until
 * then {@link NoEntries} stands in, so every figure is empty rather than wrong.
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
}
