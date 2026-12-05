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
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Loading past training into Train (FR-TRN-26): finished blocks, their sessions on the days they
 * were done, and every set, from a file made from a spreadsheet or another app. A dry run reports
 * what would be added without writing anything.
 */
public final class HistoryImportApi {

    private HistoryImportApi() {}

    /**
     * A file of past training.
     *
     * @param exercises every exercise the file uses, each matched to the library by name or alias,
     *     added from the starter library by key, or else added as your own
     * @param blocks finished blocks, oldest first; a block whose name you already have is left out,
     *     so loading the same file twice adds nothing the second time
     * @param startTime when each session started, in your timezone; "17:30" if left out. A day's
     *     first session starts with the watch's strength workout that day instead, when there is one,
     *     so the two are one session and its calories count once
     * @param sessionMinutes how long each session lasted; 60 if left out
     * @param lengthen sessions already in Train to give the same length, such as ones logged after
     *     the fact in a few minutes
     */
    public record HistoryImportFile(
            @NotEmpty @Size(max = 200) List<@Valid HistoryImportExercise> exercises,
            @NotNull @Size(max = 40) List<@Valid HistoryImportBlock> blocks,
            @Pattern(regexp = "^([01]\\d|2[0-3]):[0-5]\\d$") String startTime,
            @Min(10) @Max(240) Integer sessionMinutes,
            @Valid HistoryImportLengthen lengthen) {}

    /**
     * An exercise the file uses. A new one is added with the equipment, rule, step and muscles given
     * here, as reviewed; with no equipment or rule, the coach proposes them for you to review.
     *
     * @param name what the file calls it, and the name a new exercise gets
     * @param catalogKey the starter exercise it is, if any
     * @param aliases other names for it, such as the spreadsheet's spellings; an exercise you have
     *     by any of them is used
     * @param weightStep for a new exercise; 2.5 if left out
     * @param baseLoad for a new exercise whose rule is {@code BASE_PLUS}
     * @param primaryMuscles for a new exercise: muscle keys, such as {@code mid_chest}
     * @param secondaryMuscles for a new exercise: muscle keys it also works
     * @param notes for a new exercise
     */
    public record HistoryImportExercise(
            @NotBlank @Size(max = ExerciseApi.MAX_NAME) String name,
            @Size(max = 60) String catalogKey,
            @Size(max = 30) List<@NotBlank @Size(max = 200) String> aliases,
            Equipment equipment,
            WeightRule weightRule,

            @DecimalMin(value = "0", inclusive = false) @DecimalMax("100")
            BigDecimal weightStep,

            @DecimalMin("0") @DecimalMax("9999") BigDecimal baseLoad,
            @Size(max = ExerciseApi.MAX_MUSCLES) List<@NotBlank @Size(max = 60) String> primaryMuscles,
            @Size(max = ExerciseApi.MAX_MUSCLES) List<@NotBlank @Size(max = 60) String> secondaryMuscles,
            @Size(max = ExerciseApi.MAX_NOTES) String notes) {

        boolean described() {
            return equipment != null && weightRule != null;
        }
    }

    /**
     * @param sessions the block's session templates, in order
     * @param workouts the sessions done, oldest first
     */
    public record HistoryImportBlock(
            @NotBlank @Size(max = 60) String name,
            @NotNull @Min(1) @Max(12) Integer weeks,
            @NotEmpty @Size(max = 7) List<@Valid HistoryImportTemplate> sessions,
            @NotEmpty @Size(max = 84) List<@Valid HistoryImportWorkout> workouts) {}

    public record HistoryImportTemplate(
            @NotBlank @Size(max = 40) String name,
            @NotNull @Size(max = 30) List<@Valid HistoryImportTemplateExercise> exercises) {}

    /** @param exercise a name from the file's exercises */
    public record HistoryImportTemplateExercise(
            @NotBlank String exercise,
            @NotNull @Min(1) @Max(6) Integer sets,
            @NotNull @Min(1) @Max(100) Integer repMin,
            @NotNull @Min(1) @Max(100) Integer repMax,
            @Min(0) @Max(900) Integer restSeconds,
            @DecimalMin("0") @DecimalMax("9999") BigDecimal startLoad) {}

    /**
     * A session done.
     *
     * @param session the name of one of the block's sessions
     * @param bodyweightKg that day's bodyweight, for exercises that count it; your weigh-in that day
     *     is used if left out
     */
    public record HistoryImportWorkout(
            @NotNull LocalDate date,
            @NotNull @Min(1) @Max(12) Integer week,
            @NotBlank String session,
            @DecimalMin("20") @DecimalMax("400") BigDecimal bodyweightKg,
            @NotEmpty @Size(max = 30) List<@Valid HistoryImportWorkoutExercise> exercises) {}

    public record HistoryImportWorkoutExercise(
            @NotBlank String exercise,
            @NotEmpty @Size(max = 12) List<@Valid HistoryImportSet> sets) {}

    /**
     * @param load the weight entered; for exercises that count your bodyweight, the load you moved
     *     (bodyweight plus added weight, or bodyweight less the assistance)
     * @param unit the unit the load is in, kept with the set as written (FR-TRN-49); kg when absent
     */
    public record HistoryImportSet(
            @NotNull @DecimalMin("0") @DecimalMax("9999") BigDecimal load,
            @NotNull @Min(1) @Max(200) Integer reps,
            @Schema(nullable = true) @Nullable WeightUnit unit) {

        public HistoryImportSet(BigDecimal load, Integer reps) {
            this(load, reps, null);
        }
    }

    /** Finished sessions from one day to another that are shorter than the file's session length. */
    public record HistoryImportLengthen(
            @NotNull LocalDate from, @NotNull LocalDate to) {}

    /** Where an exercise in the file comes from. */
    public enum HistoryExerciseSource {
        /** One you already have, by name or alias. */
        EXISTING,
        /** Added from the starter library. */
        LIBRARY,
        /** Added as your own, with the coach's proposal for its muscles and rule, to review. */
        NEW
    }

    /** What a block in the file comes to. */
    public enum HistoryBlockOutcome {
        ADDED,
        /** You already have a block by this name, so it's left out. */
        ALREADY_THERE
    }

    /**
     * @param dryRun true when nothing was written
     * @param sessionsAdded sessions added, or that would be
     * @param setsAdded sets added, or that would be
     * @param lengthened sessions already in Train given the file's session length
     * @param burnsPending sessions waiting for the coach's burn estimate; ask for it with
     *     estimateSessionBurns until none remain
     * @param countedAsEntered exercises of yours that counted one side twice and now count the
     *     weight as entered, since you enter both together ({@code training.pairsEnteredAs}); their
     *     logged sets are recounted
     */
    public record HistoryImportResult(
            boolean dryRun,
            List<HistoryImportExerciseResult> exercises,
            List<HistoryImportBlockResult> blocks,
            int sessionsAdded,
            int setsAdded,
            int lengthened,
            int burnsPending,
            List<String> countedAsEntered) {}

    /** @param matched the name of the exercise used, when it's one you have or a starter one */
    public record HistoryImportExerciseResult(
            String name,
            HistoryExerciseSource source,
            @Schema(nullable = true) String matched) {}

    /**
     * @param first the first session's day
     * @param last the last session's day
     */
    public record HistoryImportBlockResult(
            String name, HistoryBlockOutcome outcome, int sessions, LocalDate first, LocalDate last) {}
}
