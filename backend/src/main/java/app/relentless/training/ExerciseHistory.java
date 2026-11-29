package app.relentless.training;

import java.util.UUID;

/**
 * What the rest of training has recorded against an exercise: template entries and logged sets.
 * The library asks it before deleting, merging or changing a weight rule.
 */
interface ExerciseHistory {

    /** Whether any block template or logged set refers to the exercise. */
    boolean isUsed(UUID userId, UUID exerciseId);

    /** Moves every template entry and set from one exercise to another, for a merge. */
    void move(UUID userId, Exercise from, Exercise to);

    /** Recounts the logged sets' counted load under the exercise's current rule (FR-TRN-22). */
    void recount(UUID userId, Exercise exercise);
}
