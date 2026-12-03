package app.relentless.library;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface FoodItemRepository extends JpaRepository<FoodItem, UUID> {

    Optional<FoodItem> findByIdAndUserId(UUID id, UUID userId);

    List<FoodItem> findByUserIdAndArchivedAtIsNull(UUID userId);

    /**
     * What isn't archived, most used first and then by name. Sorted here, as both are encrypted
     * (SPEC FR-KEY-01).
     */
    default List<FoodItem> listed(UUID userId) {
        return findByUserIdAndArchivedAtIsNull(userId).stream()
                .sorted(Comparator.comparing(FoodItem::getUseCount).reversed().thenComparing(FoodItem::getName))
                .toList();
    }

    List<FoodItem> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
