package app.relentless.library;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MealTemplateRepository extends JpaRepository<MealTemplate, UUID> {

    Optional<MealTemplate> findByIdAndUserId(UUID id, UUID userId);

    List<MealTemplate> findByUserIdAndArchivedAtIsNullOrderByUseCountDescNameAsc(UUID userId);

    List<MealTemplate> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
