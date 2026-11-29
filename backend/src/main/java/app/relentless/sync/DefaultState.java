package app.relentless.sync;

/** Whether a type is read until the user says otherwise (FR-DEV-02). */
public enum DefaultState {
    ENABLED,
    /**
     * Requested and used as soon as records arrive. Until then sync status doesn't count it as
     * missing: the M2 probe found phones that grant these types but never write them.
     */
    IF_SHARED,
    DISABLED
}
