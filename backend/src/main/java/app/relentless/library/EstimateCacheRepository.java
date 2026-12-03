package app.relentless.library;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * The phrase is encrypted (SPEC FR-KEY-01), so the person's estimates are read and matched here
 * rather than in the database. When two requests kept the same phrase at once, the latest wins.
 */
interface EstimateCacheRepository extends JpaRepository<EstimateCacheEntry, UUID> {

    List<EstimateCacheEntry> findByUserId(UUID userId);

    List<EstimateCacheEntry> findByUserIdAndModelIsNotNull(UUID userId);

    Optional<EstimateCacheEntry> findByIdAndUserId(UUID id, UUID userId);

    List<EstimateCacheEntry> findByUserIdOrderByCreatedAtAsc(UUID userId);

    default Optional<EstimateCacheEntry> forPhrase(UUID userId, String phrase) {
        return latest(findByUserId(userId), phrase);
    }

    /** Estimates from before the nutritionist have no model and aren't reused (FR-FOOD-09). */
    default Optional<EstimateCacheEntry> reusableForPhrase(UUID userId, String phrase) {
        return latest(findByUserIdAndModelIsNotNull(userId), phrase);
    }

    /** Reusable estimates whose phrase contains the fragment, most used first. */
    default List<EstimateCacheEntry> reusableContaining(UUID userId, String fragment, int limit) {
        return findByUserIdAndModelIsNotNull(userId).stream()
                .filter(e -> e.getPhraseNormalised().contains(fragment))
                .sorted(Comparator.comparing(EstimateCacheEntry::getHits).reversed())
                .limit(limit)
                .toList();
    }

    private static Optional<EstimateCacheEntry> latest(List<EstimateCacheEntry> entries, String phrase) {
        return entries.stream()
                .filter(e -> e.getPhraseNormalised().equals(phrase))
                .max(Comparator.comparing(EstimateCacheEntry::getConfirmedAt));
    }
}
