package app.relentless.context;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/context}. */
public final class ContextApi {

    static final int MAX_TITLE = 80;
    public static final int MAX_BODY = 20_000;

    private ContextApi() {}

    /**
     * @param type the stable key of the section's type, for example {@code health_medical}
     * @param covers a one-line hint of what belongs here; null for a type the user added
     * @param bodyMd the section's text as Markdown; empty until the user writes it
     * @param validFrom first day the section applies; null means no start
     * @param validTo last day the section applies; null means no end
     * @param taskScope the AI tasks that receive this section (FR-CTX-05)
     * @param version goes up by one with every change (FR-CTX-04)
     * @param sensitive the text is stored with field-level encryption (SPEC §9.2)
     * @param custom a type the user added, which can be deleted; default types can only be archived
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
            Instant updatedAt,
            boolean sensitive,
            boolean custom) {}

    /** @param sections the default types in their usual order, then the user's own by title */
    public record SectionsResponse(List<Section> sections) {}

    /** A new section of the user's own (FR-CTX-02). It starts as an empty draft. */
    public record CreateSectionRequest(
            @NotBlank @Size(max = MAX_TITLE) String title) {}

    /**
     * A change to a section. Only the fields that are present change, and the change becomes a new
     * version.
     *
     * @param expectedVersion the version the change was made from; if the section has moved on,
     *     nothing is saved and the answer is 409
     * @param validity present to set both dates at once, each null for open-ended
     * @param taskScope keys of the AI tasks that should receive the section
     */
    public record UpdateSectionRequest(
            @NotNull @Positive Integer expectedVersion,
            @Size(min = 1, max = MAX_TITLE) String title,
            @Size(max = MAX_BODY) String bodyMd,
            SectionStatus status,
            @Valid Validity validity,
            @Size(max = 20) List<@NotBlank String> taskScope) {}

    /** The days a section applies. A null date leaves that side open. */
    public record Validity(
            @Schema(nullable = true) LocalDate from,
            @Schema(nullable = true) LocalDate to) {}

    /** A section as it stood at one version. */
    public record SectionVersion(
            int version,
            String title,
            String bodyMd,
            SectionStatus status,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            List<String> taskScope,
            ChangedBy changedBy,
            Instant changedAt) {}

    /** @param versions newest first; never empty */
    public record SectionVersionsResponse(List<SectionVersion> versions) {}
}
