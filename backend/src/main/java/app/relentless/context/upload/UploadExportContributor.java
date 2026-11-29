package app.relentless.context.upload;

import app.relentless.privacy.ExportContributor;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports the proposals made from each upload, in the clear. The uploads themselves were never kept. */
@Component
@Order(48)
class UploadExportContributor implements ExportContributor {

    private final UploadService uploads;

    UploadExportContributor(UploadService uploads) {
        this.uploads = uploads;
    }

    @Override
    public String section() {
        return "uploads";
    }

    @Override
    public List<UploadApi.UploadView> export(UUID userId) {
        return uploads.export(userId);
    }
}
