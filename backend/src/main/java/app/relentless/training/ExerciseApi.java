package app.relentless.training;

import app.relentless.sessions.SessionCatalog.SetRecord;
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
     * @param baseLoad the fixed base in kg, for {@code BASE_PLUS} only
     * @param weightStep how far the weight steppers move, in kg of entered weight
     * @param reviewed false while the muscles, equipment, rule and step are a proposal to check
     * @param archivedAt set when it was archived; archived exercises keep their history
     * @param mergedIntoId set when it was merged into another exercise
     * @param catalogKey the starter exercise it came from or matches, if any
     * @param records what each of its sets records (FR-TRN-40)
     * @param unit the unit of a number it records, such as a score; null if none
     * @param sessionTypeId its session type; null for the type every exercise so far is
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
            @Schema(nullable = true) UUID sessionTypeId) {}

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
            UUID sessionTypeId) {}

    /**
     * Changes the fields that are present.
     *
     * @param reviewed true confirms the proposed muscles, equipment, rule and step
     * @param recalculatePastSets when the weight rule or base changes: true recounts the sets
     *     already logged under the new rule, false keeps them as they were counted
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
            @Size(max = 20) String unit) {}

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
