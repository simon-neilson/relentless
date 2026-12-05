package app.relentless.history;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the history of changes (FR-DATA-01, FR-HIST-01). */
@Component
@Order(60)
class HistoryExportContributor implements ExportContributor {

    private final ChangesetService changesets;

    HistoryExportContributor(ChangesetService changesets) {
        this.changesets = changesets;
    }

    @Override
    public String section() {
        return "history";
    }

    @Override
    public HistoryApi.HistoryResponse export(UUID userId) {
        return changesets.history(userId, null, null, true);
    }
}
