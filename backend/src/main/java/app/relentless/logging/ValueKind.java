package app.relentless.logging;

/** What a measurement's value is (FR-MEAS-01). */
public enum ValueKind {
    /** One number, such as weight. */
    NUMBER,
    /** Two numbers, such as blood pressure. */
    PAIR,
    TEXT
}
