package app.relentless.sessions;

import app.relentless.privacy.ExportContributor;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports your session categories and types (FR-DATA-01). */
@Component
@Order(69)
class SessionCategoryExportContributor implements ExportContributor {

    private final SessionRegistryService registry;

    SessionCategoryExportContributor(SessionRegistryService registry) {
        this.registry = registry;
    }

    @Override
    public String section() {
        return "sessionCategories";
    }

    @Override
    public SessionCategoriesApi.SessionCategoriesResponse export(UUID userId) {
        return registry.view(registry.registry(userId));
    }
}
