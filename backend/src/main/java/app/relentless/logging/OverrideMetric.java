package app.relentless.logging;

/** What an override applies to (FR-HIST-04). */
public enum OverrideMetric {
    /** A day's steps. */
    STEPS,
    /** A day's active calories. */
    ACTIVE_KCAL,
    /** One measurement reading, which can only be excluded. */
    MEASUREMENT
}
