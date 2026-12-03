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

    List<SetEntry> findByUserId(UUID userId);

    List<SetEntry> findByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    List<SetEntry> findByUserIdAndExerciseIdIn(UUID userId, Collection<UUID> exerciseIds);

    Optional<SetEntry> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    /** The exercises with a counted set in a finished session: the ones with a history to report. */
    @Query("""
            select distinct s.exerciseId from SetEntry s, WorkoutSession w
            where w.id = s.sessionId and s.userId = :userId
              and w.status = app.relentless.training.WorkoutStatus.FINISHED
              and s.kind <> app.relentless.training.SetKind.WARMUP
            """)
    Set<UUID> exercisesWithHistory(@Param("userId") UUID userId);
}
