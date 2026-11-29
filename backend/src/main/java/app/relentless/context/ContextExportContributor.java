package app.relentless.context;

import app.relentless.privacy.ExportContributor;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** Exports every context section the user has, including drafts and archived ones. */
@Component
@Order(40)
class ContextExportContributor implements ExportContributor {

    private final ContextSectionRepository sections;

    ContextExportContributor(ContextSectionRepository sections) {
        this.sections = sections;
    }

    @Override
    public String section() {
        return "context";
    }

    @Override
    public List<ExportedSection> export(UUID userId) {
        return sections.findByUserId(userId).stream()
                .sorted(Comparator.comparing(ContextSection::getCreatedAt).thenComparing(ContextSection::getType))
                .map(s -> new ExportedSection(
                        s.getType(),
                        s.getTitle(),
                        s.getBodyMd(),
                        s.getStatus(),
                        s.getValidFrom(),
                        s.getValidTo(),
                        s.getTaskScope(),
                        s.getVersion(),
                        s.getUpdatedAt()))
                .toList();
    }

    record ExportedSection(
            String type,
            String title,
            String bodyMd,
            SectionStatus status,
            LocalDate validFrom,
            LocalDate validTo,
            List<String> taskScope,
            int version,
            Instant updatedAt) {}
}
