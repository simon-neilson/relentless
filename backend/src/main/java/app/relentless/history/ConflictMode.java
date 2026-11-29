package app.relentless.history;

/**
 * What to do when later changes touched the same entries as the change being undone or reverted
 * (FR-HIST-03).
 */
public enum ConflictMode {
    /** Change nothing, and answer with the conflicts so the user can choose. */
    ASK,
    /** Leave the entries that changed later as they are, and undo the rest. */
    KEEP_LATER,
    /** Undo everything, discarding the later changes to those entries. */
    DISCARD_LATER
}
