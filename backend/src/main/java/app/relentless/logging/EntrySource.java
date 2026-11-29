package app.relentless.logging;

/** Where an entry came from (SPEC §3). */
public enum EntrySource {
    CHAT,
    PHOTO,
    /** A form, or a tap on a library chip. */
    FORM,
    IMPORT,
    BACKFILL,
    HEALTH_CONNECT,
    /** A finished gym session (M7). */
    WORKOUT
}
