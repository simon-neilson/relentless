package app.relentless.stats.source;

import app.relentless.engine.Provenance;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One measurement value (FR-MEAS-01). Excluded readings are never returned (FR-HIST-04).
 *
 * @param occurredAt when it was taken, or null when only the date is known
 * @param value2 the second number of a pair, such as diastolic blood pressure, or null
 * @param definitionGroup changes only when the type's definition changes and the versions aren't
 *     marked equivalent (FR-MEAS-05), so trends restart there
 * @param source where it came from, such as {@code chat} or {@code health_connect}
 * @param overridden whether a manual override replaced the device value
 */
public record MeasurementReading(
        LocalDate date,
        Instant occurredAt,
        double value,
        Double value2,
        int definitionGroup,
        Provenance provenance,
        String source,
        boolean overridden) {}
