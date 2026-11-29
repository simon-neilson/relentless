package app.relentless.context;

import java.util.List;

/**
 * One default section type from {@code context/section-templates.yml} (FR-CTX-02).
 *
 * @param type the stable key, for example {@code health_medical}
 * @param covers a one-line hint of what belongs in the section
 * @param tasks the AI tasks that receive the section by default (FR-CTX-05)
 * @param sensitive the section's text is stored with field-level encryption (SPEC §9.2)
 */
public record SectionTemplate(String type, String title, String covers, List<String> tasks, boolean sensitive) {}
