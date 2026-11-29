package app.relentless.sync;

/** What a Health Connect record type becomes (FR-DEV-02). */
public enum StoredAs {
    /** Part of the day's activity entry, from Health Connect's own daily total. */
    DAILY_ACTIVITY,
    /** An activity entry, or attached to a workout logged in the app that it overlaps. */
    EXERCISE,
    MEASUREMENT,
    SLEEP,
    /** Daily summaries, plus raw samples for a while. */
    HEART_RATE,
    NOT_IMPORTED
}
