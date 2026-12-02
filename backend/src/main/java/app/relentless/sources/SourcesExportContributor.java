package app.relentless.sources;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports your source connections, without their tokens (FR-SRC-05, FR-DATA-01). */
@Component
@Order(81)
class SourcesExportContributor implements ExportContributor {

    private final SourcesService sources;

    SourcesExportContributor(SourcesService sources) {
        this.sources = sources;
    }

    @Override
    public String section() {
        return "sourceConnections";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        return sources.export(userId);
    }
}
