package app.relentless.logging;

/** Where a day stands (SPEC §3, §5.1). */
public enum DayStatus {
    /** Still being logged. */
    OPEN,
    /** Finished logging, by the user or automatically after the cut-off hour the next day. */
    CLOSED,
    /** Nothing logged. */
    UNLOGGED,
    /** Finished, and all of its food was back-filled from recall. */
    RECONSTRUCTED
}
