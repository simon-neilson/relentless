package app.relentless.consent;

import app.relentless.privacy.ExportContributor;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the full consent history, including withdrawn grants. */
@Component
@Order(20)
class ConsentExportContributor implements ExportContributor {

    private final ConsentRepository consents;

    ConsentExportContributor(ConsentRepository consents) {
        this.consents = consents;
    }

    @Override
    public String section() {
        return "consents";
    }

    @Override
    public List<ExportedConsent> export(UUID userId) {
        return consents.findByUserIdOrderByGrantedAtAsc(userId).stream()
                .map(c -> new ExportedConsent(c.getKind(), c.getVersion(), c.getGrantedAt(), c.getWithdrawnAt()))
                .toList();
    }

    record ExportedConsent(ConsentKind kind, int version, Instant grantedAt, Instant withdrawnAt) {}
}
