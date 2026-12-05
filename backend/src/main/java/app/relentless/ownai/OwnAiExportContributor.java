package app.relentless.ownai;

import app.relentless.privacy.ExportContributor;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the person's own AI connection: the provider, models and the key's last four characters, never the key (FR-OWN-06). */
@Component
@Order(77)
class OwnAiExportContributor implements ExportContributor {

    private final OwnAiService service;

    OwnAiExportContributor(OwnAiService service) {
        this.service = service;
    }

    @Override
    public String section() {
        return "ownAi";
    }

    @Override
    public Map<String, Object> export(UUID userId) {
        return service.exportBound(userId).orElse(Map.of());
    }
}
