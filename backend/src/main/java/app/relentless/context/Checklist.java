package app.relentless.context;

import java.util.List;

/**
 * The default coverage checklist of one section type, from {@code context/coverage-templates.yml}
 * (FR-INT-01, SPEC Appendix A).
 *
 * @param sectionType a type from {@code context/section-templates.yml}
 * @param reviewDays how long an active section of this type can go unchanged before it is flagged
 *     as stale (FR-CTX-07); null for never
 */
public record Checklist(String sectionType, Integer reviewDays, List<ChecklistItem> items) {}
