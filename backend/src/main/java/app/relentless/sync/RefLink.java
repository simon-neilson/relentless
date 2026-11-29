package app.relentless.sync;

/** What a synced record became (see {@code external_ref.link}). */
public enum RefLink {
    /** An entry or row created from it. */
    OWN,
    /** A measurement logged by hand that it matched (FR-DEV-06). */
    MERGED,
    /** A workout logged in the app that it overlaps (FR-DEV-06). */
    ATTACHED
}
