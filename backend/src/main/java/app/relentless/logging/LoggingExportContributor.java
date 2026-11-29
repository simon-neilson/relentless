package app.relentless.logging;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Exports every entry, deleted ones included, and the user's measurement types (FR-DATA-01).
 * Sensitive values are exported in the clear: the export is the user's own copy.
 */
@Component
@Order(50)
class LoggingExportContributor implements app.relentless.privacy.ExportContributor {

    private final EntryService entries;
    private final MeasurementTypeService types;

    LoggingExportContributor(EntryService entries, MeasurementTypeService types) {
        this.entries = entries;
        this.types = types;
    }

    @Override
    public String section() {
        return "logging";
    }

    @Override
    public Map<String, Object> export(UUID userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("measurementTypes", types.all(userId).stream().map(types::view).toList());
        out.put(
                "entries",
                entries.entriesBound(userId, LocalDate.of(1900, 1, 1), LocalDate.of(2999, 12, 31), null, true));
        return out;
    }
}
