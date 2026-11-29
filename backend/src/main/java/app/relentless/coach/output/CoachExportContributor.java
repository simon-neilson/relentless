package app.relentless.coach.output;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every briefing, review and answer the coach has written, in the clear. */
@Component
@Order(80)
class CoachExportContributor implements ExportContributor {

    private final CoachOutputStore store;

    CoachExportContributor(CoachOutputStore store) {
        this.store = store;
    }

    @Override
    public String section() {
        return "coaching";
    }

    @Override
    public List<CoachApi.CoachOutput> export(UUID userId) {
        return store.export(userId);
    }
}
