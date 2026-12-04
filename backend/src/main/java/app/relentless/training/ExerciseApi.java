package app.relentless.training;

import app.relentless.sessions.SessionCatalog.SetRecord;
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
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Request and response shapes for {@code /api/v1/exercises} and {@code /api/v1/muscles}. */
public final class ExerciseApi {

    static final int MAX_NAME = 80;
    static final int MAX_ALIASES = 10;
    static final int MAX_NOTES = 1000;
    static final int MAX_MUSCLES = 12;

    private ExerciseApi() {}

    /** Every muscle group, in order, with its muscles. */
    public record MuscleGroupsResponse(List<MuscleGroupItem> groups) {}

    /** @param custom the user added it */
    public record MuscleGroupItem(UUID id, String key, String name, boolean custom, List<MuscleItem> muscles) {}

    public record MuscleItem(UUID id, String key, String name, boolean custom) {}

    /** A muscle of the user's own, in one of the groups. */
    public record AddMuscleRequest(
            @NotNull UUID groupId, @NotBlank @Size(max = 40) String name) {}

    public record ExercisesResponse(List<ExerciseItem> exercises) {}

    /**
     * An exercise in the library.
     *
     * @param baseLoad the fixed base, for {@code BASE_PLUS} only, in {@code weightUnit}
     * @param weightStep how far the weight steppers move, in {@code weightUnit}
     * @param weightUnit the unit its weights are in: its own, else the gym-weights default
     *     (FR-TRN-49)
     * @param ownWeightUnit its own unit; null when it follows the default
     * @param reviewed false while the muscles, equipment, rule and step are a proposal to check
     * @param archivedAt set when it was archived; archived exercises keep their history
     * @param mergedIntoId set when it was merged into another exercise
     * @param catalogKey the starter exercise it came from or matches, if any
     * @param records what each of its sets records (FR-TRN-40)
     * @param unit the unit of a number it records, such as a score; null if none
     * @param sessionTypeId its session type; null for the type every exercise so far is
     * @param barLoad the bar it's loaded on, in {@code weightUnit}, for the plate calculator
     *     (FR-TRN-20); null until set
     */
    public record ExerciseItem(
            UUID id,
            String name,
            List<String> aliases,
            Equipment equipment,
            WeightRule weightRule,
            @Schema(nullable = true) BigDecimal baseLoad,
            BigDecimal weightStep,
            int defaultRestSeconds,
            String notes,
            boolean reviewed,
            List<ExerciseMuscleItem> muscles,
            @Schema(nullable = true) Instant archivedAt,
            @Schema(nullable = true) UUID mergedIntoId,
            @Schema(nullable = true) String catalogKey,
            List<SetRecord> records,
            @Schema(nullable = true) String unit,
            @Schema(nullable = true) UUID sessionTypeId,
            WeightUnit weightUnit,
            @Schema(nullable = true) WeightUnit ownWeightUnit,
            @Schema(nullable = true) BigDecimal barLoad) {}

    /** An exercise's own unit for weights, or the gym-weights default (FR-TRN-49). */
    public enum WeightUnitChoice {
        DEFAULT,
        KG,
        LB;

        /** The exercise's own unit: null for the default. */
        WeightUnit own() {
            return switch (this) {
                case DEFAULT -> null;
                case KG -> WeightUnit.KG;
                case LB -> WeightUnit.LB;
            };
        }
    }

    public record ExerciseMuscleItem(UUID muscleId, String key, String name, String groupKey, MuscleRole role) {}

    public record MuscleAssignment(
            @NotNull UUID muscleId, @NotNull MuscleRole role) {}

    /**
     * A new exercise.
     *
     * @param baseLoad required for {@code BASE_PLUS}, ignored otherwise
     * @param defaultRestSeconds leave out for the {@code training.defaultRestSeconds} setting
     * @param records what each set records; leave out to start from its session type's (FR-TRN-40)
     * @param unit the unit of a number it records, such as a score
     * @param sessionTypeId its session type; leave out for the type every exercise so far is
     * @param weightUnit its own unit for weights; leave out to follow the gym-weights default.
     *     baseLoad and weightStep are in the unit it ends up with (FR-TRN-49)
     */
    public record CreateExerciseRequest(
            @NotBlank @Size(max = MAX_NAME) String name,
            @Size(max = MAX_ALIASES) List<@NotBlank @Size(max = MAX_NAME) String> aliases,
            @NotNull Equipment equipment,
            @NotNull WeightRule weightRule,
            @DecimalMin("0") @DecimalMax("9999") BigDecimal baseLoad,

            @NotNull @DecimalMin(value = "0", inclusive = false) @DecimalMax("100")
            BigDecimal weightStep,

            @Min(0) @Max(900) Integer defaultRestSeconds,
            @Size(max = MAX_NOTES) String notes,
            @Size(max = MAX_MUSCLES) List<@Valid MuscleAssignment> muscles,
            @Size(min = 1, max = 7) List<@NotNull SetRecord> records,
            @Size(max = 20) String unit,
            UUID sessionTypeId,
            @Schema(nullable = true) @Nullable WeightUnitChoice weightUnit) {

        public CreateExerciseRequest(
                String name,
                List<String> aliases,
                Equipment equipment,
                WeightRule weightRule,
                BigDecimal baseLoad,
                BigDecimal weightStep,
                Integer defaultRestSeconds,
                String notes,
                List<MuscleAssignment> muscles,
                List<SetRecord> records,
                String unit,
                UUID sessionTypeId) {
            this(
                    name,
                    aliases,
                    equipment,
                    weightRule,
                    baseLoad,
                    weightStep,
                    defaultRestSeconds,
                    notes,
                    muscles,
                    records,
                    unit,
                    sessionTypeId,
                    null);
        }
    }

    /**
     * Changes the fields that are present.
     *
     * @param reviewed true confirms the proposed muscles, equipment, rule and step
     * @param recalculatePastSets when the weight rule or base changes: true recounts the sets
     *     already logged under the new rule, false keeps them as they were counted
     * @param weightUnit its own unit for weights, or DEFAULT to follow the gym-weights default
     *     (FR-TRN-49). Sets already logged keep theirs: relabel them with {@code POST
     *     /exercises/{id}/relabel-sets}. baseLoad and weightStep are in the unit it ends up with
     * @param barLoad the bar it's loaded on, for the plate calculator (FR-TRN-20), in the unit it
     *     ends up with
     */
    public record UpdateExerciseRequest(
            @Size(max = MAX_NAME) String name,
            @Size(max = MAX_ALIASES) List<@NotBlank @Size(max = MAX_NAME) String> aliases,
            Equipment equipment,
            WeightRule weightRule,
            @DecimalMin("0") @DecimalMax("9999") BigDecimal baseLoad,

            @DecimalMin(value = "0", inclusive = false) @DecimalMax("100")
            BigDecimal weightStep,

            @Min(0) @Max(900) Integer defaultRestSeconds,
            @Size(max = MAX_NOTES) String notes,
            @Size(max = MAX_MUSCLES) List<@Valid MuscleAssignment> muscles,
            Boolean reviewed,
            Boolean recalculatePastSets,
            @Size(min = 1, max = 7) List<@NotNull SetRecord> records,
            @Size(max = 20) String unit,
            @Schema(nullable = true) @Nullable WeightUnitChoice weightUnit,

            @Schema(nullable = true) @Nullable @DecimalMin("0") @DecimalMax("200")
            BigDecimal barLoad) {

        public UpdateExerciseRequest(
                String name,
                List<String> aliases,
                Equipment equipment,
                WeightRule weightRule,
                BigDecimal baseLoad,
                BigDecimal weightStep,
                Integer defaultRestSeconds,
                String notes,
                List<MuscleAssignment> muscles,
                Boolean reviewed,
                Boolean recalculatePastSets,
                List<SetRecord> records,
                String unit) {
            this(
                    name,
                    aliases,
                    equipment,
                    weightRule,
                    baseLoad,
                    weightStep,
                    defaultRestSeconds,
                    notes,
                    muscles,
                    reviewed,
                    recalculatePastSets,
                    records,
                    unit,
                    null,
                    null);
        }
    }

    /**
     * Says the exercise's sets were typed in {@code unit} (FR-TRN-49): the numbers stay, so 66 kg
     * becomes 66 lb. Records, comparisons, volumes and burns are worked out again.
     *
     * @param setIds the sets to relabel; leave out for every set of the exercise typed in the other
     *     unit. To undo, send the ids a relabel returned, with the unit they were in
     */
    public record RelabelSetsRequest(
            @NotNull WeightUnit unit,

            @Schema(nullable = true) @Nullable @Size(max = 5000)
            List<@NotNull UUID> setIds) {}

    /**
     * @param setIds the sets relabelled
     * @param from the unit they were typed in before, to undo with
     */
    public record RelabelSetsResponse(List<UUID> setIds, WeightUnit unit, WeightUnit from) {}

    /**
     * Exercises in the library that are likely the same one, to offer a merge (FR-TRN-02).
     *
     * @param groups each group's exercises, two or more, whose names or aliases share their words
     */
    public record ExerciseDuplicatesResponse(List<ExerciseDuplicateGroup> groups) {}

    /** Exercises that are likely the same one, in name order. */
    public record ExerciseDuplicateGroup(List<ExerciseItem> exercises) {}

    /** Merges this exercise into another: its history moves there and its name becomes an alias. */
    public record MergeExerciseRequest(@NotNull UUID intoId) {}

    /**
     * The exercise kept after a merge, and the merge, to undo it with {@code POST
     * /exercises/merges/{mergeId}/undo}.
     */
    public record ExerciseMergeResult(ExerciseItem exercise, UUID mergeId) {}

    /** A group of likely duplicates that are not the same exercise (FR-TRN-02). */
    public record DismissDuplicatesRequest(
            @NotNull @Size(min = 2, max = 20) List<@NotNull UUID> exerciseIds) {}

    /**
     * What happened to a removed exercise.
     *
     * @param archived true when it has history, so it was archived instead of deleted
     */
    public record RemoveExerciseResponse(boolean archived) {}

    /**
     * Exercise names read from a gym log's block grid (FR-TRN-02, FR-BACK-06), grouped by the session
     * they appear in.
     */
    public record ImportExercisesRequest(
            @NotEmpty @Size(max = 14) List<@Valid ImportSession> sessions) {}

    public record ImportSession(
            @NotBlank @Size(max = 40) String name,
            @NotEmpty @Size(max = 30) List<@NotBlank @Size(max = MAX_NAME) String> exercises) {}

    /**
     * @param created new exercises, each a proposal to review
     * @param existing names that matched an exercise already in the library, by name or alias
     * @param proposedByCoach false when the coach couldn't be asked (no AI consent, or it failed),
     *     so the new exercises have plain defaults to fill in
     */
    public record ImportExercisesResponse(
            List<ExerciseItem> created, List<ExerciseItem> existing, boolean proposedByCoach) {}

    /**
     * The starter exercises you haven't got yet (FR-TRN-02). One you already have, by its key, its
     * name or an alias, is left out.
     *
     * @param credit where the starter library comes from, to show beside it
     */
    public record CatalogExercisesResponse(List<CatalogExerciseItem> exercises, String credit) {}

    /** A starter exercise. Adding it puts a copy in your library, which you can then change. */
    public record CatalogExerciseItem(
            String key,
            String name,
            List<String> aliases,
            Equipment equipment,
            WeightRule weightRule,
            BigDecimal weightStep,
            String notes,
            List<ExerciseMuscleItem> muscles) {}
}
