package app.relentless.context;

/** Who made a version of a section (SPEC §8.4). The coach never changes context unapproved (FR-CTX-08). */
public enum ChangedBy {
    USER,
    COACH_APPROVED
}
