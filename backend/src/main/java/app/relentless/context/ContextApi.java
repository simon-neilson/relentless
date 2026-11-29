package app.relentless.context;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/context}. */
public final class ContextApi {

    private ContextApi() {}

    /**
     * @param type the stable key of the section's type, for example {@code health_medical}
     * @param covers a one-line hint of what belongs here; null for a type the user added
     * @param bodyMd the section's text as Markdown; empty until the user writes it
     * @param validFrom first day the section applies; null means no start
     * @param validTo last day the section applies; null means no end
     * @param taskScope the AI tasks that receive this section (FR-CTX-05)
     * @param version goes up by one with every change (FR-CTX-04)
     */
    public record Section(
            UUID id,
            String type,
            String title,
            @Schema(nullable = true) String covers,
            String bodyMd,
            SectionStatus status,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            List<String> taskScope,
            int version,
            Instant updatedAt) {}

    /** @param sections the default types in their usual order, then the user's own by title */
    public record SectionsResponse(List<Section> sections) {}
}
