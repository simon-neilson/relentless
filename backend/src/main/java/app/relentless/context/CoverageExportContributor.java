package app.relentless.context;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Exports every section's coverage checklist: the items, the user's own included, with the status
 * and note of each. Notes on sensitive sections are exported in the clear, as the sections are.
 */
@Component
@Order(45)
class CoverageExportContributor implements ExportContributor {

    private final CoverageService coverage;

    CoverageExportContributor(CoverageService coverage) {
        this.coverage = coverage;
    }

    @Override
    public String section() {
        return "coverage";
    }

    @Override
    public CoverageApi.CoverageResponse export(UUID userId) {
        return coverage.export(userId);
    }
}
