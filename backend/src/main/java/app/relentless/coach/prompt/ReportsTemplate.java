package app.relentless.coach.prompt;

import org.springframework.stereotype.Component;

/**
 * The default Reports template (FR-COACH-01, P1), from the versioned {@code coach/reports-default.md}.
 * New users start from it, and the coach follows it while their own Reports section is empty.
 */
@Component
public final class ReportsTemplate {

    static final String RESOURCE = "coach/reports-default.md";

    private final VersionedText template = VersionedText.read(RESOURCE, "reports-template-version");

    public int version() {
        return template.version();
    }

    public String markdown() {
        return template.text();
    }
}
