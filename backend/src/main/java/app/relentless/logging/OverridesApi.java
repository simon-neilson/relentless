package app.relentless.logging;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/overrides} (FR-HIST-04). */
public final class OverridesApi {

    private OverridesApi() {}

    /**
     * @param value the replacement, or the amount to add; none for EXCLUDE
     * @param targetEntryId for EXCLUDE of one reading or entry, which one
     */
    public record OverrideRequest(
            @NotNull LocalDate date,
            @NotNull OverrideMetric metric,
            @NotNull OverrideMode mode,

            @Schema(nullable = true) @DecimalMin("-300000") @DecimalMax("300000")
            BigDecimal value,

            @NotBlank @Size(max = 300) String reason,
            @Schema(nullable = true) UUID targetEntryId) {}

    public record OverrideView(
            UUID id,
            LocalDate date,
            OverrideMetric metric,
            OverrideMode mode,
            @Schema(nullable = true) BigDecimal value,
            String reason,
            @Schema(nullable = true) UUID targetEntryId,
            Instant createdAt) {}

    /** @param changesetId undo it with {@code POST /changesets/{id}/undo} */
    public record OverrideResult(
            UUID changesetId, @Schema(nullable = true) OverrideView override) {}

    public record OverridesResponse(List<OverrideView> overrides) {}

    /**
     * A day's figure after overrides: the override if there is one, otherwise the device value,
     * otherwise the logged value (FR-HIST-04).
     *
     * @param value null when there is no data, or the day is excluded
     * @param device the sum of device entries, if any
     * @param logged the sum of entries logged by hand
     * @param overridden an override changed the figure
     */
    public record EffectiveValue(
            @Schema(nullable = true) BigDecimal value,
            @Schema(nullable = true) BigDecimal device,
            @Schema(nullable = true) BigDecimal logged,
            boolean overridden) {}

    /** The effective figures for a day. */
    public record EffectiveDay(LocalDate date, EffectiveValue steps, EffectiveValue activeKcal) {}
}
