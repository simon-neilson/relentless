package app.relentless.logging;

/** Where an entry came from (SPEC §3). */
public enum EntrySource {
    CHAT,
    PHOTO,
    /** A form, or a tap on a library chip. */
    FORM,
    IMPORT,
    BACKFILL,
    /** A backfilled estimate worked out from a weight change across a gap (FR-BACK-08). */
    ESTIMATE,
    HEALTH_CONNECT,
    /** A finished gym session (M7). */
    WORKOUT
}
