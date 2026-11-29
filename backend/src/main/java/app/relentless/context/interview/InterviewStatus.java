package app.relentless.context.interview;

/** Where an interview stands. */
public enum InterviewStatus {
    /** Asking questions. */
    ACTIVE,
    /** Put aside, to resume later (FR-INT-04). */
    PAUSED,
    /** The draft is ready for the user to edit and approve (FR-INT-06). */
    REVIEW,
    /** Approved: the section has the new text. */
    FINISHED,
    /** Thrown away, or replaced by a new interview of the same section. */
    ABANDONED;

    boolean isOpen() {
        return this == ACTIVE || this == PAUSED || this == REVIEW;
    }
}
