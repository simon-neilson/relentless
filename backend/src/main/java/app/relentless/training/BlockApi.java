package app.relentless.training;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for {@code /api/v1/blocks}. */
public final class BlockApi {

    private BlockApi() {}

    public record BlocksResponse(List<BlockItem> blocks) {}

    /**
     * A block: its sessions, each an ordered list of exercises, repeated for {@code weeks} weeks.
     *
     * @param startDate the Monday-or-whenever it started; null until it is activated
     * @param endedAt when it was completed or ended early
     */
    public record BlockItem(
            UUID id,
            String name,
            int weeks,
            @Schema(nullable = true) LocalDate startDate,
            BlockStatus status,
            @Schema(nullable = true) UUID copiedFromBlockId,
            @Schema(nullable = true) Instant endedAt,
            List<SessionItem> sessions) {}

    public record SessionItem(UUID id, int ord, String name, List<TemplateExerciseItem> exercises) {}

    /**
     * @param restSeconds the rest in effect: the template's, or the exercise's default
     * @param restIsDefault true when the template doesn't set its own rest
     * @param startLoad the entered load to suggest when there's no history yet
     * @param supersetWithNext done back to back with the next exercise
     */
    public record TemplateExerciseItem(
            UUID id,
            int ord,
            UUID exerciseId,
            String exerciseName,
            WeightRule weightRule,
            BigDecimal weightStep,
            int sets,
            int repMin,
            int repMax,
            int restSeconds,
            boolean restIsDefault,
            @Schema(nullable = true) BigDecimal startLoad,
            boolean supersetWithNext,
            String notes) {}

    /**
     * A whole block, as the builder saves it. On an edit, sessions and exercises that carry the id
     * of an existing one keep it (so logged sets stay linked); the rest are new, and any left out
     * are removed.
     */
    public record SaveBlockRequest(
            @NotBlank @Size(max = 60) String name,
            @NotNull @Min(1) @Max(12) Integer weeks,
            LocalDate startDate,
            @NotEmpty @Size(max = 7) List<@Valid SessionInput> sessions) {}

    public record SessionInput(
            UUID id,
            @NotBlank @Size(max = 40) String name,
            @Size(max = 30) List<@Valid TemplateExerciseInput> exercises) {}

    /** @param restSeconds leave out to use the exercise's default rest */
    public record TemplateExerciseInput(
            UUID id,
            @NotNull UUID exerciseId,
            @NotNull @Min(1) @Max(6) Integer sets,
            @NotNull @Min(1) @Max(100) Integer repMin,
            @NotNull @Min(1) @Max(100) Integer repMax,
            @Min(0) @Max(900) Integer restSeconds,
            @DecimalMin("0") @DecimalMax("9999") BigDecimal startLoad,
            Boolean supersetWithNext,
            @Size(max = 300) String notes) {}

    /** A copy of a block to start the next one (FR-TRN-06). Leave the name out to reuse it. */
    public record CopyBlockRequest(@Size(max = 60) String name, LocalDate startDate) {}
}
