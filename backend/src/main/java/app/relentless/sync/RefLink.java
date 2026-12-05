package app.relentless.sync;

/** What a synced record became (see {@code external_ref.link}). */
public enum RefLink {
    /** An entry or row created from it. */
    OWN,
    /** A measurement logged by hand that it matched (FR-DEV-06). */
    MERGED,
    /** A workout logged in the app that it overlaps (FR-DEV-06). */
    ATTACHED,
    /**
     * Another app's reading of the same thing that won (FR-DEV-06, D74): the entry it points at is
     * that reading's. It counts nowhere, and is weighed again if the winner goes.
     */
    OUTRANKED
}
