package app.relentless.stats.calc;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every engine parameter set the user has had in effect (FR-DATA-01). */
@Component
@Order(65)
class CalcProfileExportContributor implements ExportContributor {

    private final CalcProfileService profiles;

    CalcProfileExportContributor(CalcProfileService profiles) {
        this.profiles = profiles;
    }

    @Override
    public String section() {
        return "calcProfiles";
    }

    @Override
    public List<CalcProfileApi.Profile> export(UUID userId) {
        return profiles.list(userId).history();
    }
}
