package app.relentless.context.interview;

/** Where an interview stands. */
public enum InterviewStatus {
    /** Asking questions. */
    ACTIVE,
    /** Put aside, to resume later (FR-INT-04). */
    PAUSED,
    /**
     * A draft waiting for the user to approve. Only interviews drafted before drafts were saved
     * straight away (FR-INT-06) are left in it.
     */
    REVIEW,
    /** Done: the section has the new text, and is active. */
    FINISHED,
    /** Thrown away, or replaced by a new interview of the same section. */
    ABANDONED;

    boolean isOpen() {
        return this == ACTIVE || this == PAUSED || this == REVIEW;
    }
}
