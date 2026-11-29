package app.relentless.training;

/** Where a finished session's active kcal came from (FR-TRN-14, SPEC §5.6). */
public enum KcalSource {
    /** The watch's exercise session that overlapped it. */
    WATCH,
    /** Duration × the rate learned for the session template from watch-recorded sessions. */
    LEARNED,
    /** Duration × {@code training.defaultKcalPerMin}, until a rate has been learned. */
    DEFAULT
}
