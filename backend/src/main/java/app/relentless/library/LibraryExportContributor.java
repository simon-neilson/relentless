package app.relentless.library;

import app.relentless.privacy.ExportContributor;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the library and the estimate cache (FR-DATA-01). */
@Component
@Order(55)
class LibraryExportContributor implements ExportContributor {

    private final LibraryService library;
    private final EstimateCache cache;

    LibraryExportContributor(LibraryService library, EstimateCache cache) {
        this.library = library;
        this.cache = cache;
    }

    @Override
    public String section() {
        return "library";
    }

    @Override
    public Map<String, Object> export(UUID userId) {
        Map<String, Object> out = new java.util.LinkedHashMap<>(library.export(userId));
        out.put("estimateCache", cache.export(userId));
        return out;
    }
}
