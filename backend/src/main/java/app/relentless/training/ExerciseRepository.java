package app.relentless.training;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ExerciseRepository extends JpaRepository<Exercise, UUID> {

    List<Exercise> findByUserIdOrderByNameAsc(UUID userId);

    List<Exercise> findByUserIdAndArchivedAtIsNullOrderByNameAsc(UUID userId);

    List<Exercise> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    Optional<Exercise> findByIdAndUserId(UUID id, UUID userId);

    long countByUserIdAndArchivedAtIsNull(UUID userId);
}
