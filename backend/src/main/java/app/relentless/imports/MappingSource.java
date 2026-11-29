package app.relentless.imports;

/** Where an import's mapping came from. */
public enum MappingSource {
    /** Recognised from the headers, such as the old Diet sheet. */
    DETECTED,
    /** Proposed by Claude. */
    AI,
    /** Set or edited by the user. */
    USER
}
