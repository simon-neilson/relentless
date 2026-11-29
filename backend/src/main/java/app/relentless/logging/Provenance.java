package app.relentless.logging;

/** How an entry's numbers were obtained (SPEC §3, P3). */
public enum Provenance {
    /** Weighed, read from a label, measured, or imported from a device. */
    PRECISE,
    /** From a description or photo. */
    ESTIMATED,
    /** Back-filled from general recall. */
    RECONSTRUCTED
}
