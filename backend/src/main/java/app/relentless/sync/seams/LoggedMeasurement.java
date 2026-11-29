package app.relentless.sync.seams;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A measurement logged by hand, which a device reading may merge with (FR-DEV-06). */
public record LoggedMeasurement(
        UUID id, Instant at, double value, @Nullable Double value2) {}
