package app.relentless.library;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface FoodEstimateRepository extends JpaRepository<FoodEstimate, UUID> {

    Optional<FoodEstimate> findByUserIdAndFoodNormalisedAndBasis(UUID userId, String food, String basis);

    List<FoodEstimate> findTop20ByUserIdAndFoodNormalisedContainingOrderByHitsDesc(UUID userId, String fragment);

    List<FoodEstimate> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
