package app.relentless.library;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MealTemplateRepository extends JpaRepository<MealTemplate, UUID> {

    Optional<MealTemplate> findByIdAndUserId(UUID id, UUID userId);

    List<MealTemplate> findByUserIdAndArchivedAtIsNull(UUID userId);

    /**
     * What isn't archived, most used first and then by name. Sorted here, as both are encrypted
     * (SPEC FR-KEY-01).
     */
    default List<MealTemplate> listed(UUID userId) {
        return findByUserIdAndArchivedAtIsNull(userId).stream()
                .sorted(Comparator.comparing(MealTemplate::getUseCount)
                        .reversed()
                        .thenComparing(MealTemplate::getName))
                .toList();
    }

    List<MealTemplate> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
