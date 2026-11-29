package app.relentless.settings;

import app.relentless.privacy.ExportContributor;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Exports the settings the user has changed; everything else is the published default. */
@Component
@Order(30)
class SettingsExportContributor implements ExportContributor {

    private final SettingsService settings;

    SettingsExportContributor(SettingsService settings) {
        this.settings = settings;
    }

    @Override
    public String section() {
        return "settings";
    }

    @Override
    public Map<String, JsonNode> export(UUID userId) {
        return settings.overriddenValues(userId);
    }
}
