package app.relentless.library;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The food and its basis are encrypted (SPEC FR-KEY-01), so the person's estimates are read and
 * matched here rather than in the database. When two requests kept the same one at once, the
 * latest wins.
 */
interface FoodEstimateRepository extends JpaRepository<FoodEstimate, UUID> {

    List<FoodEstimate> findByUserId(UUID userId);

    List<FoodEstimate> findByUserIdOrderByCreatedAtAsc(UUID userId);

    default Optional<FoodEstimate> forFood(UUID userId, String food, String basis) {
        return findByUserId(userId).stream()
                .filter(e -> e.getFoodNormalised().equals(food) && e.getBasis().equals(basis))
                .max(Comparator.comparing(FoodEstimate::getUpdatedAt));
    }

    /** Estimates whose food contains the fragment, most used first. */
    default List<FoodEstimate> containing(UUID userId, String fragment, int limit) {
        return findByUserId(userId).stream()
                .filter(e -> e.getFoodNormalised().contains(fragment))
                .sorted(Comparator.comparing(FoodEstimate::getHits).reversed())
                .limit(limit)
                .toList();
    }
}
