package app.relentless.logging;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/measurement-types} (FR-MEAS-01, FR-MEAS-04, FR-MEAS-05). */
public final class MeasurementTypesApi {

    private MeasurementTypesApi() {}

    /**
     * Exactly what a type measures (FR-MEAS-04).
     *
     * @param what what and where, such as "around the belly, just below the navel"
     * @param how how it's taken
     * @param timing when it's taken
     * @param equipment what it's taken with
     */
    @Schema(name = "MeasurementDefinition")
    public record Definition(
            @NotNull @Size(max = 500) String what,
            @NotNull @Size(max = 500) String how,
            @NotNull @Size(max = 500) String timing,
            @NotNull @Size(max = 500) String equipment) {}

    /**
     * @param definitionConfirmed you've confirmed or edited the definition; seeded ones start unconfirmed
     * @param accepts units a value can also be entered in, converted to {@code unit}
     * @param sensitive values are stored encrypted (SPEC §9.2)
     * @param seeded one of the app's starting types; types you add can be archived like these
     */
    public record MeasurementTypeView(
            UUID id,
            String key,
            String label,
            String unit,
            ValueKind valueKind,
            List<String> aliases,
            List<String> accepts,
            boolean sensitive,
            boolean seeded,

            @Schema(nullable = true, description = "What a seeded type is for, such as which estimate uses it")
            String purpose,

            Definition definition,
            int definitionVersion,
            boolean definitionConfirmed,
            @Schema(nullable = true) Instant archivedAt) {}

    public record MeasurementTypesResponse(List<MeasurementTypeView> types) {}

    /** A type of your own (FR-MEAS-01). */
    @Schema(name = "CreateMeasurementTypeRequest")
    public record CreateTypeRequest(
            @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,39}")
            String key,

            @NotBlank @Size(max = 60) String label,
            @NotNull @Size(max = 20) String unit,
            @NotNull ValueKind valueKind,
            @Size(max = 10) List<@NotBlank @Size(max = 40) String> aliases,
            @NotNull @Valid Definition definition) {}

    /**
     * A change to a type. Only fields that are present change.
     *
     * @param definition a changed definition starts a new version (FR-MEAS-05)
     * @param equivalentToPrevious with a new definition: values under it compare with earlier ones
     * @param confirm confirm the current definition as it is
     * @param archived archive or bring back the type
     */
    @Schema(name = "UpdateMeasurementTypeRequest")
    public record UpdateTypeRequest(
            @Size(min = 1, max = 60) String label,
            @Size(max = 10) List<@NotBlank @Size(max = 40) String> aliases,
            @Valid Definition definition,
            Boolean equivalentToPrevious,
            Boolean confirm,
            Boolean archived) {}

    /**
     * @param equivalentToPrevious you said values under this version compare with the one before
     */
    @Schema(name = "MeasurementDefinitionVersion")
    public record DefinitionVersion(
            int version, Definition definition, boolean equivalentToPrevious, Instant changedAt) {}

    /** @param versions newest first */
    @Schema(name = "MeasurementDefinitionVersionsResponse")
    public record DefinitionVersionsResponse(List<DefinitionVersion> versions) {}
}
