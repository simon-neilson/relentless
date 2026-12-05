package app.relentless.training;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ExerciseRepository extends JpaRepository<Exercise, UUID> {

    List<Exercise> findByUserId(UUID userId);

    List<Exercise> findByUserIdAndArchivedAtIsNull(UUID userId);

    /** By name, sorted here as names are encrypted (SPEC FR-KEY-01). */
    Comparator<Exercise> BY_NAME = Comparator.comparing(Exercise::getName, String.CASE_INSENSITIVE_ORDER)
            .thenComparing(Exercise::getName);

    default List<Exercise> findByUserIdOrderByNameAsc(UUID userId) {
        return findByUserId(userId).stream()
                .sorted(BY_NAME)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    default List<Exercise> findByUserIdAndArchivedAtIsNullOrderByNameAsc(UUID userId) {
        return findByUserIdAndArchivedAtIsNull(userId).stream()
                .sorted(BY_NAME)
                .collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    }

    List<Exercise> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    Optional<Exercise> findByIdAndUserId(UUID id, UUID userId);

    long countByUserIdAndArchivedAtIsNull(UUID userId);
}
