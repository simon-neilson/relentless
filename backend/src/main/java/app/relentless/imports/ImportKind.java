package app.relentless.imports;

/** What was uploaded (FR-BACK-06). */
public enum ImportKind {
    CSV,
    XLSX,
    /** Plain text such as diary notes or a chat export, read as dated passages. */
    TEXT
}
