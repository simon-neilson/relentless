package app.relentless.imports;

/** Where an import is up to. */
public enum ImportStatus {
    /** Parsed, but nothing says which column is which yet: ask Claude, or map it yourself. */
    NEEDS_MAPPING,
    /** A mapping is set: check it, choose how the days come in, then run it. */
    MAPPED,
    /** Waiting to be itemised by Claude. */
    QUEUED,
    /** Claude is itemising the notes, a batch of days at a time. */
    RUNNING,
    /** The draft is ready to review. */
    READY,
    FAILED
}
