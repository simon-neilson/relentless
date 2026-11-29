package app.relentless.context;

/** How much a checklist item matters to its section (FR-INT-01). */
public enum Importance {
    /** The section isn't complete without it; the guided interview aims to cover every one. */
    CORE,
    /** Worth having, and weighs less in the coverage figure. */
    USEFUL
}
