package app.relentless.training;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface WorkoutExerciseRepository extends JpaRepository<WorkoutExercise, UUID> {

    List<WorkoutExercise> findBySessionIdOrderByOrdAsc(UUID sessionId);

    List<WorkoutExercise> findBySessionIdInOrderByOrdAsc(Collection<UUID> sessionIds);

    Optional<WorkoutExercise> findByIdAndUserId(UUID id, UUID userId);

    List<WorkoutExercise> findByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    boolean existsByUserIdAndExerciseId(UUID userId, UUID exerciseId);
}
