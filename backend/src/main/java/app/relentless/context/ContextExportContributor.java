package app.relentless.context;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Exports every context section the user has, drafts and archived ones included, with its history.
 * Sensitive sections are exported in the clear: the export is the user's own copy.
 */
@Component
@Order(40)
class ContextExportContributor implements ExportContributor {

    private final ContextService context;

    ContextExportContributor(ContextService context) {
        this.context = context;
    }

    @Override
    public String section() {
        return "context";
    }

    @Override
    public List<ContextService.ExportedSection> export(UUID userId) {
        return context.export(userId);
    }
}
