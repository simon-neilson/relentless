package app.relentless.training;

/** Where a finished session's active kcal came from (FR-TRN-14, SPEC §5.6). */
public enum KcalSource {
    /**
     * The largest burn a device measured for it: a watch's exercise session that overlapped it, or
     * the Relentless watch app's own measure (FR-WATCH-08), whichever is larger.
     */
    WATCH,
    /**
     * The coach's estimate from the session's sets, reps, loads and timing, with the person's
     * context (the {@code session_burn} task).
     */
    COACH,
    /**
     * Duration × the rate learned for the session template from watch-recorded sessions: a
     * stand-in until the coach's estimate arrives, or when the AI is off.
     */
    LEARNED,
    /** Duration × {@code training.defaultKcalPerMin}, until a rate has been learned. */
    DEFAULT
}
