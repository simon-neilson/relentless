package app.relentless.context;

/** Where a checklist item stands (FR-INT-05). */
public enum CoverageStatus {
    /** Nothing recorded yet. This is the state of an item with no {@code coverage_state} row. */
    NOT_COVERED,
    COVERED,
    PARTIAL,
    /** Passed over for now. It still counts as a gap. */
    SKIPPED,
    /** Doesn't apply to this person, so it is left out of the coverage figure. */
    NOT_RELEVANT
}
