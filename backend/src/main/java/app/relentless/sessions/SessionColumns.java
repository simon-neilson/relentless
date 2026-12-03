package app.relentless.sessions;

/**
 * The encrypted columns of a person's session categories, types and totals (SPEC FR-KEY-01), by the
 * names their values are sealed under. Plain SQL writes them, so {@code SealingBackfill} lists them
 * too.
 */
final class SessionColumns {

    static final String CATEGORY_NAME = "session_category.name";
    static final String CATEGORY_ICON = "session_category.icon";
    static final String CATEGORY_DESCRIPTION = "session_category.description";
    static final String CATEGORY_COACH_BRIEF = "session_category.coach_brief";
    static final String CATEGORY_PROMPTS = "session_category.prompts";

    static final String TYPE_NAME = "session_type.name";
    static final String TYPE_ICON = "session_type.icon";
    static final String TYPE_ALIASES = "session_type.aliases";
    static final String TYPE_TOTALS = "session_type.totals";
    static final String TYPE_HEADLINE_TOTAL = "session_type.headline_total";
    static final String TYPE_PROMPTS = "session_type.prompts";

    static final String TOTAL_NAME = "session_total.name";
    static final String TOTAL_VALUE = "session_total.value";
    static final String TOTAL_UNIT = "session_total.unit";

    private SessionColumns() {}
}
