package app.relentless.library;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface FoodItemRepository extends JpaRepository<FoodItem, UUID> {

    Optional<FoodItem> findByIdAndUserId(UUID id, UUID userId);

    List<FoodItem> findByUserIdAndArchivedAtIsNullOrderByUseCountDescNameAsc(UUID userId);

    List<FoodItem> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
