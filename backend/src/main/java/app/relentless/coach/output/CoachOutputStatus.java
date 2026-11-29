package app.relentless.coach.output;

/** Where a coaching output stands. */
public enum CoachOutputStatus {
    /** Being written now. */
    GENERATING,
    /** Finished and readable. */
    READY,
    /** It couldn't be written; nothing half-written is shown. */
    FAILED
}
