package app.relentless.library;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface EstimateCacheRepository extends JpaRepository<EstimateCacheEntry, UUID> {

    Optional<EstimateCacheEntry> findByUserIdAndPhraseNormalised(UUID userId, String phrase);

    /** Estimates from before the nutritionist have no model and aren't reused (FR-FOOD-09). */
    Optional<EstimateCacheEntry> findByUserIdAndPhraseNormalisedAndModelIsNotNull(UUID userId, String phrase);

    List<EstimateCacheEntry> findTop20ByUserIdAndPhraseNormalisedContainingAndModelIsNotNullOrderByHitsDesc(
            UUID userId, String fragment);

    Optional<EstimateCacheEntry> findByIdAndUserId(UUID id, UUID userId);

    List<EstimateCacheEntry> findTop20ByUserIdAndPhraseNormalisedContainingOrderByHitsDesc(
            UUID userId, String fragment);

    List<EstimateCacheEntry> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
