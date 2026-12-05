package app.relentless.sync.seams;

import org.jspecify.annotations.Nullable;

/**
 * A device reading's entry as it stands, for weighing it against another app's (FR-DEV-06).
 *
 * @param value systolic for blood pressure
 * @param value2 diastolic for blood pressure, otherwise null
 * @param deleted whether the user has deleted it in the app, which stands
 */
public record StoredReading(double value, @Nullable Double value2, boolean deleted) {}
