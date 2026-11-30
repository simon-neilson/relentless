package app.relentless.context;

/**
 * Who made a version of a section (SPEC §8.4). The coach never changes context unapproved
 * (FR-CTX-08). The guided interview saves the section it drafts from the person's own answers
 * straight away (FR-INT-06); the history keeps the version before it, to review or restore.
 */
public enum ChangedBy {
    USER,
    COACH_APPROVED,
    /** Drafted by the guided interview from the person's answers. */
    INTERVIEW
}
