package app.relentless.context;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface UserChecklistItemRepository extends JpaRepository<UserChecklistItem, UUID> {

    /** In the order they were added. */
    List<UserChecklistItem> findByUserIdOrderByCreatedAtAscItemKeyAsc(UUID userId);

    List<UserChecklistItem> findBySectionIdAndUserIdOrderByCreatedAtAscItemKeyAsc(UUID sectionId, UUID userId);

    Optional<UserChecklistItem> findBySectionIdAndUserIdAndItemKey(UUID sectionId, UUID userId, String itemKey);

    long countBySectionId(UUID sectionId);
}
