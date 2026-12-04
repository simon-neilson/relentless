package app.relentless.training;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/**
 * Bringing your history in from another workout app (FR-TRN-50): its CSV export, read as
 * finished sessions on the days and at the times they were done. Sessions already in Relentless,
 * from Train or logged another way, are left out, so nothing is counted twice.
 */
public final class WorkoutCsvImportApi {

    private WorkoutCsvImportApi() {}

    /** The unit a file's weights are in. */
    public enum WorkoutCsvWeightUnit {
        KG,
        LB
    }

    /** Why a session in the file is left out. */
    public enum WorkoutCsvDuplicateReason {
        /** A session in Train on that day overlaps it in time, or has most of its exercises. */
        IN_TRAIN,
        /** You logged a session of the same type that day, in chat, a form or a photo, or a source did. */
        LOGGED
    }

    /** Where an exercise in the file comes from. */
    public enum WorkoutCsvExerciseSource {
        /** One you already have, by name, alias or the same words. */
        EXISTING,
        /** Added from the starter library. */
        LIBRARY,
        /** Added as your own: the coach proposes its muscles and rule, to review. */
        NEW
    }

    /**
     * What a file adds, or would add.
     *
     * @param dryRun true when nothing was written
     * @param weightUnit the unit its weights were read in
     * @param unitFromFile true when the file says its unit; otherwise it was the one given, and the
     *     person should confirm it
     * @param sessionsInFile every session the file holds
     * @param sessionsAdded sessions added, or that would be
     * @param setsAdded sets added, or that would be
     * @param first the first new session's day; null when there are none
     * @param last the last new session's day; null when there are none
     * @param duplicates sessions left out as already here, oldest first, at most 100 listed
     * @param duplicateCount every session left out as already here
     * @param exercises the file's exercises and where each comes from
     * @param leftOut what else was left out, in a sentence each
     * @param burnsPending sessions waiting for the coach's burn estimate; ask for it with
     *     estimateSessionBurns until none remain
     */
    public record WorkoutCsvImportResult(
            boolean dryRun,
            WorkoutCsvWeightUnit weightUnit,
            boolean unitFromFile,
            int sessionsInFile,
            int sessionsAdded,
            int setsAdded,
            @Schema(nullable = true) LocalDate first,
            @Schema(nullable = true) LocalDate last,
            List<WorkoutCsvDuplicate> duplicates,
            int duplicateCount,
            List<WorkoutCsvExercise> exercises,
            List<String> leftOut,
            int burnsPending) {}

    /**
     * A session in the file left out.
     *
     * @param matched what it matches: the session in Train, or the activity logged
     */
    public record WorkoutCsvDuplicate(
            LocalDate date,
            String name,
            WorkoutCsvDuplicateReason reason,
            @Schema(nullable = true) String matched) {}

    /**
     * @param name what the file calls it
     * @param matched the name of the exercise used, when it's one you have or a starter one
     * @param sets its sets in the sessions added
     */
    public record WorkoutCsvExercise(
            String name,
            WorkoutCsvExerciseSource source,
            @Schema(nullable = true) String matched,
            int sets) {}
}
