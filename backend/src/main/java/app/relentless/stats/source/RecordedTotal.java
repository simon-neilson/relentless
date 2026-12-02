package app.relentless.stats.source;

import app.relentless.engine.Provenance;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A figure a connected source brought for one of a person's session types, on the day it was read
 * (FR-SRC-04), such as a progress count on a page they shared.
 *
 * @param typeKey the session type's key
 * @param total the key of the type's total
 * @param readAt when it was saved, which orders a day's readings
 */
public record RecordedTotal(
        LocalDate date, String typeKey, String total, double value, Provenance provenance, Instant readAt) {}
