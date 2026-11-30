package app.relentless.bodyphoto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports body photos: details, figures and each processed image as a Base64 PNG (FR-PHOTO-09, FR-DATA-01). */
@Component
@Order(51)
class BodyPhotoExportContributor implements app.relentless.privacy.ExportContributor {

    private final BodyPhotoService service;

    BodyPhotoExportContributor(BodyPhotoService service) {
        this.service = service;
    }

    @Override
    public String section() {
        return "bodyPhotos";
    }

    @Override
    public List<Map<String, Object>> export(UUID userId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (BodyPhotosApi.BodyPhotoView v :
                service.viewsBound(userId, LocalDate.of(1900, 1, 1), LocalDate.of(2999, 12, 31), true)) {
            Map<String, Object> photo = new LinkedHashMap<>();
            photo.put("photo", v);
            if (!v.purged()) {
                photo.put(
                        "imagePngBase64",
                        Base64.getEncoder()
                                .encodeToString(
                                        service.imageBound(userId, v.id(), app.relentless.privacy.AuditActor.USER)));
            }
            out.add(photo);
        }
        return out;
    }
}
