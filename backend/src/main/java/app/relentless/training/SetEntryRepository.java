package app.relentless.training;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SetEntryRepository extends JpaRepository<SetEntry, UUID> {

    List<SetEntry> findBySessionIdOrderBySetNoAsc(UUID sessionId);

    List<SetEntry> findBySessionIdInOrderBySetNoAsc(Collection<UUID> sessionIds);

    /** One exercise's sets in some sessions: far less to read than every set of every session. */
    List<SetEntry> findBySessionIdInAndExerciseId(Collection<UUID> sessionIds, UUID exerciseId);

    List<SetEntry> findByUserId(UUID userId);

    List<SetEntry> findByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    List<SetEntry> findByUserIdAndExerciseIdIn(UUID userId, Collection<UUID> exerciseIds);

    Optional<SetEntry> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    /** Whether any set counts the person's bodyweight (FR-TRN-22), for what a manager may see (FR-SHR-05). */
    boolean existsByUserIdAndWeightRuleIn(UUID userId, Collection<WeightRule> rules);

    /**
     * The session types of finished sessions with a set of weight and reps: the sessions every
     * {@code training.*} figure reads. A session without a type comes back as null.
     */
    @Query("""
            select distinct w.sessionTypeId from SetEntry s, WorkoutSession w
            where s.userId = :userId and w.id = s.sessionId
              and w.status = app.relentless.training.WorkoutStatus.FINISHED
              and s.reps is not null and s.loadCounted is not null
            """)
    List<UUID> findTypesWithWeightAndReps(@Param("userId") UUID userId);

    /** The exercises with a counted set in a finished session: the ones with a history to report. */
    @Query("""
            select distinct s.exerciseId from SetEntry s, WorkoutSession w
            where w.id = s.sessionId and s.userId = :userId
              and w.status = app.relentless.training.WorkoutStatus.FINISHED
              and s.kind <> app.relentless.training.SetKind.WARMUP
            """)
    Set<UUID> exercisesWithHistory(@Param("userId") UUID userId);
}
