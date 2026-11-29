package app.relentless.context.targets;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every derived target with its history. Text from sensitive sections is exported in the clear. */
@Component
@Order(46)
class TargetsExportContributor implements ExportContributor {

    private final TargetService targets;

    TargetsExportContributor(TargetService targets) {
        this.targets = targets;
    }

    @Override
    public String section() {
        return "targets";
    }

    @Override
    public List<TargetService.ExportedTarget> export(UUID userId) {
        return targets.export(userId);
    }
}
