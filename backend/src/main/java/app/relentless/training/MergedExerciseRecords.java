package app.relentless.training;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * After a merge, works the personal records out again over the combined history, so records
 * the merged exercise held move to the one kept, and only the best of both stands (FR-TRN-13).
 * Runs in the merge's transaction.
 */
@Component
class MergedExerciseRecords {

    private final WorkoutLogChanges workouts;

    MergedExerciseRecords(WorkoutLogChanges workouts) {
        this.workouts = workouts;
    }

    @EventListener
    void on(ExerciseMergedEvent event) {
        workouts.recordsFrom(event.userId(), event.from());
    }
}
