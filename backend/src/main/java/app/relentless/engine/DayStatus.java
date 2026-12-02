package app.relentless.engine;

/** Where a day's logging stands (SPEC §3, §5.1). */
public enum DayStatus {
    /** Still being logged. Left out of the expenditure model. */
    OPEN,
    /**
     * Finished: closed by the user, or automatically after the cut-off hour the next day. A day that
     * closed on its own with no food logged still has no intake (see {@link DayInput#intake}).
     */
    CLOSED,
    /** Closed with nothing logged. Counts as missing, never as zero. */
    UNLOGGED,
    /** Back-filled from recall (FR-BACK-03). Counts, at {@code bmr.weightReconstructed}. */
    RECONSTRUCTED;

    /** Whether the day's intake is complete enough to use in the expenditure model. */
    public boolean isComplete() {
        return this == CLOSED || this == RECONSTRUCTED;
    }
}
