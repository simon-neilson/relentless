package app.relentless.library;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ActivityItemRepository extends JpaRepository<ActivityItem, UUID> {

    Optional<ActivityItem> findByIdAndUserId(UUID id, UUID userId);

    List<ActivityItem> findByUserIdAndArchivedAtIsNullOrderByUseCountDescNameAsc(UUID userId);

    List<ActivityItem> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
