package app.relentless.library;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ActivityItemRepository extends JpaRepository<ActivityItem, UUID> {

    Optional<ActivityItem> findByIdAndUserId(UUID id, UUID userId);

    List<ActivityItem> findByUserIdAndArchivedAtIsNull(UUID userId);

    /**
     * What isn't archived, most used first and then by name. Sorted here, as both are encrypted
     * (SPEC FR-KEY-01).
     */
    default List<ActivityItem> listed(UUID userId) {
        return findByUserIdAndArchivedAtIsNull(userId).stream()
                .sorted(Comparator.comparing(ActivityItem::getUseCount)
                        .reversed()
                        .thenComparing(ActivityItem::getName))
                .toList();
    }

    List<ActivityItem> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
