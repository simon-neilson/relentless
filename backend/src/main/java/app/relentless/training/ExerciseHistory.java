package app.relentless.training;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What the rest of training has recorded against an exercise: template entries and logged sets.
 * The library asks it before deleting, merging or changing a weight rule.
 */
interface ExerciseHistory {

    /** Whether any block template or logged set refers to the exercise. */
    boolean isUsed(UUID userId, UUID exerciseId);

    /**
     * Moves every template entry, session entry and set from one exercise to another, for a merge,
     * and says what moved so it can be put back.
     */
    Moved move(UUID userId, Exercise from, Exercise to);

    /**
     * Puts back what a merge moved, where it still belongs to the exercise kept. Returns when the
     * earliest session holding a set put back started.
     */
    Optional<Instant> moveBack(UUID userId, Moved moved, UUID intoId, UUID backTo);

    /**
     * What a merge moved.
     *
     * @param from when the earliest session holding a moved set started: records from then on have
     *     to be worked out again, since they now compare against both exercises' sets
     */
    record Moved(List<UUID> templateIds, List<UUID> workoutIds, List<UUID> setIds, Optional<Instant> from) {}

    /** Recounts the logged sets' counted load under the exercise's current rule (FR-TRN-22). */
    void recount(UUID userId, Exercise exercise);

    /** The exercises with a counted set in a finished session: the ones with a history to report. */
    Set<UUID> withHistory(UUID userId);
}
