package app.relentless.context.targets;

/** Where a derived target stands (FR-CTX-06). Only {@link #CONFIRMED} targets are used. */
public enum TargetStatus {
    /** Put forward, waiting for the user to confirm, edit or reject it. */
    PROPOSED,
    CONFIRMED,
    /** Turned down. Kept so the same target isn't proposed again. */
    REJECTED,
    /** Was confirmed and is no longer wanted, for example once its date has passed. */
    RETIRED
}
