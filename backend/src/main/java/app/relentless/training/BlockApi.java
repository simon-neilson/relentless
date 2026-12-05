package app.relentless.training;

import app.relentless.user.WeightUnit;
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

    /**
     * @param sessionTypeId its session type (FR-TRN-39)
     * @param clinicianPlan who set it and when, when it's a clinician's plan (FR-TRN-43). The coach
     *     follows it and never proposes a change to it.
     */
    public record SessionItem(
            UUID id,
            int ord,
            String name,
            @Schema(nullable = true) UUID sessionTypeId,
            List<TemplateExerciseItem> exercises,
            @Schema(nullable = true) ClinicianPlan clinicianPlan) {}

    /**
     * A session set by a clinician (FR-TRN-43). Only you change it.
     *
     * @param setBy who set it, in your words
     * @param setOn when they set it
     * @param reviewOn when they next review it
     */
    public record ClinicianPlan(
            @NotBlank @Size(max = 80) String setBy,
            @Schema(nullable = true) LocalDate setOn,
            @Schema(nullable = true) LocalDate reviewOn) {}

    /**
     * @param restSeconds the rest in effect: the template's, or the exercise's default
     * @param restIsDefault true when the template doesn't set its own rest
     * @param startLoad the entered load to suggest when there's no history yet, in {@code weightUnit}
     * @param supersetWithNext done back to back with the next exercise
     * @param weightStep in {@code weightUnit}
     * @param weightUnit the exercise's unit for weights (FR-TRN-49)
     * @param restAfter "Rest after each set": the default for its sets' Rest tick (FR-TRN-05)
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
            String notes,
            @Schema(nullable = true) Integer targetSeconds,
            @Schema(nullable = true) BigDecimal targetMeters,
            @Schema(nullable = true) Integer targetCount,
            WeightUnit weightUnit,
            boolean restAfter) {}

    /**
     * A whole block, as the builder saves it. On an edit, sessions and exercises that carry the id
     * of an existing one keep it (so logged sets stay linked); the rest are new, and any left out
     * are removed.
     *
     * @param copiedFromBlockId on a create, the block this one is a copy of (FR-TRN-24); ignored on
     *     an edit
     * @param activate on a create, true starts the new block now and ends the one running; left out
     *     or false, it starts only when no block is running. Ignored on an edit.
     */
    public record SaveBlockRequest(
            @NotBlank @Size(max = 60) String name,
            @NotNull @Min(1) @Max(12) Integer weeks,
            LocalDate startDate,
            @NotEmpty @Size(max = 7) List<@Valid SessionInput> sessions,
            UUID copiedFromBlockId,
            Boolean activate) {}

    /**
     * @param sessionTypeId its session type (FR-TRN-39); left out, a new one is what Train always was
     * @param clinicianPlan who set it, when it's a clinician's plan (FR-TRN-43); left out, it isn't
     */
    public record SessionInput(
            UUID id,
            @NotBlank @Size(max = 40) String name,
            @Size(max = 30) List<@Valid TemplateExerciseInput> exercises,
            UUID sessionTypeId,
            @Valid ClinicianPlan clinicianPlan) {

        public SessionInput(UUID id, String name, List<TemplateExerciseInput> exercises) {
            this(id, name, exercises, null, null);
        }

        public SessionInput(UUID id, String name, List<TemplateExerciseInput> exercises, UUID sessionTypeId) {
            this(id, name, exercises, sessionTypeId, null);
        }
    }

    /**
     * @param restSeconds leave out to use the exercise's default rest
     * @param sets 1 to 6 for an exercise of weight and reps (D19), up to 30 otherwise (FR-TRN-40)
     * @param targetSeconds what each set aims for, where the exercise records a time; likewise
     *     targetMeters for a distance and targetCount for a count
     * @param restAfter "Rest after each set" (FR-TRN-05); left out, on
     */
    public record TemplateExerciseInput(
            UUID id,
            @NotNull UUID exerciseId,
            @NotNull @Min(1) @Max(30) Integer sets,
            @NotNull @Min(1) @Max(100) Integer repMin,
            @NotNull @Min(1) @Max(100) Integer repMax,
            @Min(0) @Max(900) Integer restSeconds,

            @Schema(description = "In the exercise's unit for weights (FR-TRN-49)") @DecimalMin("0") @DecimalMax("9999")
            BigDecimal startLoad,

            Boolean supersetWithNext,
            @Size(max = 300) String notes,
            @Min(1) @Max(86400) Integer targetSeconds,
            @DecimalMin("0.1") @DecimalMax("1000000") BigDecimal targetMeters,
            @Min(1) @Max(100000) Integer targetCount,
            Boolean restAfter) {}

    /** A copy of a block to start the next one (FR-TRN-06). Leave the name out to reuse it. */
    public record CopyBlockRequest(@Size(max = 60) String name, LocalDate startDate) {}

    /** The standard splits a new block can start from (FR-TRN-23). */
    public record SplitTemplatesResponse(List<SplitTemplateItem> templates) {}

    /** A split, with the exercises each session starts with. */
    public record SplitTemplateItem(
            String key, String name, String description, int weeks, List<SplitTemplateSession> sessions) {}

    public record SplitTemplateSession(String name, List<String> exercises) {}

    /**
     * A block filled in from a split, ready to edit in the builder. Nothing is saved: send it to
     * {@code POST /api/v1/blocks} to keep it. Its name is the split's name.
     */
    public record BlockDraft(String name, int weeks, List<BlockDraftSession> sessions) {}

    /**
     * @param sessionTypeId its session type, for a session kept from the block it builds on
     * @param clinicianPlan a clinician's plan kept exactly as it was (FR-TRN-43)
     */
    public record BlockDraftSession(
            String name,
            List<BlockDraftExercise> exercises,
            @Schema(nullable = true) UUID sessionTypeId,
            @Schema(nullable = true) ClinicianPlan clinicianPlan) {

        public BlockDraftSession(String name, List<BlockDraftExercise> exercises) {
            this(name, exercises, null, null);
        }
    }

    /**
     * An exercise from your library, with the split's sets, reps and rest.
     *
     * @param restSeconds null for the exercise's own default rest
     */
    public record BlockDraftExercise(
            UUID exerciseId,
            String exerciseName,
            WeightRule weightRule,
            BigDecimal weightStep,
            int defaultRestSeconds,
            int sets,
            int repMin,
            int repMax,
            @Schema(nullable = true) Integer restSeconds,
            @Schema(nullable = true) BigDecimal startLoad,
            @Schema(nullable = true) String notes,
            @Schema(nullable = true) Integer targetSeconds,
            @Schema(nullable = true) BigDecimal targetMeters,
            @Schema(nullable = true) Integer targetCount,
            WeightUnit weightUnit) {

        public BlockDraftExercise(
                UUID exerciseId,
                String exerciseName,
                WeightRule weightRule,
                BigDecimal weightStep,
                int defaultRestSeconds,
                int sets,
                int repMin,
                int repMax,
                Integer restSeconds,
                WeightUnit weightUnit) {
            this(
                    exerciseId,
                    exerciseName,
                    weightRule,
                    weightStep,
                    defaultRestSeconds,
                    sets,
                    repMin,
                    repMax,
                    restSeconds,
                    null,
                    null,
                    null,
                    null,
                    null,
                    weightUnit);
        }
    }
}
