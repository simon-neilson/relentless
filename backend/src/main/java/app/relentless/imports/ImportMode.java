package app.relentless.imports;

/** How the imported days come in (FR-BACK-06). */
public enum ImportMode {
    /** One daily total per day, with the notes kept. Costs no AI. */
    DAILY_TOTALS,
    /** Claude itemises each day's notes into entries, at the cost shown before it runs. */
    ITEMISED
}
