package app.relentless.sessions;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every category and type proposed to you, answered or not (FR-DATA-01). */
@Component
@Order(88)
class SessionProposalExportContributor implements ExportContributor {

    private final SessionProposals proposals;

    SessionProposalExportContributor(SessionProposals proposals) {
        this.proposals = proposals;
    }

    @Override
    public String section() {
        return "sessionProposals";
    }

    @Override
    public List<SessionCategoriesApi.SessionProposalView> export(UUID userId) {
        return proposals.all(userId);
    }
}
