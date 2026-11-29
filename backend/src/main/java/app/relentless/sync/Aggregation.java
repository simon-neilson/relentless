package app.relentless.sync;

/** How a day of a type is summarised for the engine and for Claude (FR-DEV-02). */
public enum Aggregation {
    SUM,
    SESSIONS,
    MIN_AVG_MAX,
    LATEST,
    MEAN,
    NONE
}
