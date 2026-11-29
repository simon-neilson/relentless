package app.relentless.sync.seams;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

/**
 * A measurement reading from Health Connect.
 *
 * @param measurementType the measurement type's key, from the registry
 * @param value the reading, in the registry's unit; systolic for blood pressure
 * @param value2 diastolic for blood pressure, otherwise null
 */
public record DeviceMeasurement(
        String externalId,
        String measurementType,
        Instant at,
        double value,
        @Nullable Double value2,
        DeviceProvenance provenance)
        implements DeviceEntry {}
