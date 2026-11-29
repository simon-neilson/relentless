package app.relentless.stats.source;

import app.relentless.engine.ProvenanceMix;
import java.time.LocalDate;

/**
 * One day's value of a metric.
 *
 * @param mix where the value came from, as amounts or shares
 * @param reconstructed whether the day was back-filled from recall (FR-TRD-03)
 * @param partial whether the day is still open, so the value may still change
 */
public record DailyValue(LocalDate date, double value, ProvenanceMix mix, boolean reconstructed, boolean partial) {}
