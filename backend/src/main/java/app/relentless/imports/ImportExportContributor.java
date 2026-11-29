package app.relentless.imports;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every import with its parsed rows (FR-DATA-01). */
@Component
@Order(57)
class ImportExportContributor implements app.relentless.privacy.ExportContributor {

    private final ImportService imports;

    ImportExportContributor(ImportService imports) {
        this.imports = imports;
    }

    @Override
    public String section() {
        return "imports";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        return imports.exportBound(userId);
    }
}
