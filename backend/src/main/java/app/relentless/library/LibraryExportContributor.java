package app.relentless.library;

import app.relentless.privacy.ExportContributor;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the library, the estimate cache and the nutritionist's kept estimates (FR-DATA-01). */
@Component
@Order(55)
class LibraryExportContributor implements ExportContributor {

    private final LibraryService library;
    private final EstimateCache cache;
    private final FoodEstimates foodEstimates;

    LibraryExportContributor(LibraryService library, EstimateCache cache, FoodEstimates foodEstimates) {
        this.library = library;
        this.cache = cache;
        this.foodEstimates = foodEstimates;
    }

    @Override
    public String section() {
        return "library";
    }

    @Override
    public Map<String, Object> export(UUID userId) {
        Map<String, Object> out = new java.util.LinkedHashMap<>(library.export(userId));
        out.put("estimateCache", cache.export(userId));
        out.put("foodEstimates", foodEstimates.export(userId));
        return out;
    }
}
