package app.relentless.coach.proposals;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every change the coach suggested to the user's context, and what became of it. */
@Component
@Order(82)
class ProposalsExportContributor implements ExportContributor {

    private final ProposalService proposals;

    ProposalsExportContributor(ProposalService proposals) {
        this.proposals = proposals;
    }

    @Override
    public String section() {
        return "contextProposals";
    }

    @Override
    public List<ProposalsApi.ContextEdit> export(UUID userId) {
        return proposals.export(userId);
    }
}
