package app.relentless.context.targets;

import app.relentless.context.ContextApi;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/context/targets}. */
public final class TargetsApi {

    public static final int MAX_NAME = 120;
    public static final int MAX_UNIT = 20;
    public static final int MAX_RATIONALE = 300;
    public static final String METRIC_PATTERN = "^[a-z][a-z0-9_.]{0,59}$";

    private TargetsApi() {}

    /**
     * A measurable target one of your sections implies (FR-CTX-06).
     *
     * @param sectionId the section it comes from; a target can't exist without one
     * @param metric what is measured, as a stable key such as {@code protein_g}
     * @param value the figure; the lower bound when {@code comparator} is BETWEEN
     * @param valueHigh the upper bound of a BETWEEN target; null otherwise
     * @param validFrom first day the target applies; null means no start
     * @param validTo last day the target applies, or the day a BY_DATE target is due; null for none
     * @param rationale which part of the section it comes from; empty for one you added
     * @param version goes up by one with every change
     * @param sourceChanged the section has changed since the target was proposed or last confirmed,
     *     so it's worth checking the target still fits
     * @param summary the target in words, such as "Daily protein: at least 180 g a day"
     */
    public record Target(
            UUID id,
            UUID sectionId,
            String sectionType,
            String sectionTitle,
            String name,
            String metric,
            TargetComparator comparator,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal valueHigh,
            String unit,
            TargetCadence cadence,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            String rationale,
            TargetStatus status,
            TargetOrigin origin,
            int version,
            boolean sourceChanged,
            String summary,
            Instant updatedAt) {}

    /** @param targets in section order, then as they were added */
    public record TargetsResponse(List<Target> targets) {}

    /**
     * What saving a section's text did to its goals (D78).
     *
     * @param checked whether the section was looked at: only a section in use that holds goals is
     * @param waiting how many of the section's suggestions, new goals or changes to goals, now wait
     *     on To check
     */
    public record GoalChangesResponse(boolean checked, int waiting) {}

    /** A target of your own, added to a section. It starts confirmed. */
    public record CreateTargetRequest(
            @NotBlank @Size(max = MAX_NAME) String name,
            @NotBlank @Pattern(regexp = METRIC_PATTERN) String metric,
            @NotNull TargetComparator comparator,
            @NotNull BigDecimal value,
            BigDecimal valueHigh,
            @Size(max = MAX_UNIT) String unit,
            @NotNull TargetCadence cadence,
            LocalDate validFrom,
            LocalDate validTo) {}

    /**
     * A change to a target: an edit, a decision, or both. Only the fields that are present change,
     * and the change becomes a new version.
     *
     * @param expectedVersion the version the change was made from; if the target has moved on,
     *     nothing is saved and the answer is 409
     * @param valueHigh only used when the comparator is, or becomes, BETWEEN
     * @param validity present to set both dates at once, each null for open-ended
     * @param status CONFIRMED to accept a proposal, REJECTED to turn it down, RETIRED to put a
     *     confirmed target away
     */
    public record UpdateTargetRequest(
            @NotNull @Positive Integer expectedVersion,
            @Size(min = 1, max = MAX_NAME) String name,
            @Pattern(regexp = METRIC_PATTERN) String metric,
            TargetComparator comparator,
            BigDecimal value,
            BigDecimal valueHigh,
            @Size(max = MAX_UNIT) String unit,
            TargetCadence cadence,
            @Valid ContextApi.Validity validity,
            TargetStatus status) {}

    /** A target as it stood at one version. */
    public record TargetVersion(
            int version,
            String name,
            String metric,
            TargetComparator comparator,
            BigDecimal value,
            @Schema(nullable = true) BigDecimal valueHigh,
            String unit,
            TargetCadence cadence,
            @Schema(nullable = true) LocalDate validFrom,
            @Schema(nullable = true) LocalDate validTo,
            TargetStatus status,
            TargetOrigin changedBy,
            Instant changedAt,
            String summary) {}

    /** @param versions newest first; never empty */
    public record TargetVersionsResponse(List<TargetVersion> versions) {}
}
