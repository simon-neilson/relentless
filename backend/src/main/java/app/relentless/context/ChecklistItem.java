package app.relentless.context;

/**
 * One item of a section's coverage checklist (FR-INT-01).
 *
 * @param key stable within the section; statuses are stored against it
 * @param hint what to find out: shown under the label and given to the interview agent
 * @param reviewDays how long the item can go unreviewed once covered (FR-CTX-07); null for none
 * @param custom the user added it, so it can be removed
 */
public record ChecklistItem(
        String key, String label, String hint, Importance importance, Integer reviewDays, boolean custom) {}
