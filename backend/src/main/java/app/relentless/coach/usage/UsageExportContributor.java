package app.relentless.coach.usage;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the user's AI usage: one row per call, with counts and cost but no content. */
@Component
@Order(80)
class UsageExportContributor implements ExportContributor {

    private final UsageLedger ledger;

    UsageExportContributor(UsageLedger ledger) {
        this.ledger = ledger;
    }

    @Override
    public String section() {
        return "aiUsage";
    }

    @Override
    public List<UsageApi.ExportedUsage> export(UUID userId) {
        return ledger.export(userId);
    }
}
