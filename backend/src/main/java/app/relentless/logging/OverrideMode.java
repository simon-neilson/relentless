package app.relentless.logging;

/** How an override changes the automatic value (FR-HIST-04). */
public enum OverrideMode {
    /** "Steps were 12,000, not 6,000." */
    REPLACE,
    /** "Add 4,000 steps, the watch was in the golf bag." */
    ADD,
    /** A bad reading, left out of charts and the engine. */
    EXCLUDE
}
