package app.relentless.history;

/** Where a changeset came from (FR-HIST-01). */
public enum ChangeOrigin {
    /** A chat message, typed or spoken (§4.16). */
    CHAT,
    /** A form or a tap, such as a library chip. */
    FORM,
    PHOTO,
    IMPORT,
    BACKFILL,
    /** A backfilled estimate worked out from a weight change across a gap (FR-BACK-08). */
    ESTIMATE,
    /** Device data from Health Connect (M5). */
    SYNC,
    /** A coach suggestion the user accepted. */
    COACH,
    /** A finished gym session (M7). */
    WORKOUT,
    UNDO,
    REVERT,
    /** Sessions a connected source brought in (SPEC §4.21). */
    SOURCE
}
