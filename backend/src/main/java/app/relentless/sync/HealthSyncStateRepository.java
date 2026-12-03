package app.relentless.sync;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface HealthSyncStateRepository extends JpaRepository<HealthSyncState, UUID> {

    List<HealthSyncState> findByUserId(UUID userId);

    List<HealthSyncState> findByUserIdAndHub(UUID userId, String hub);

    Optional<HealthSyncState> findByUserIdAndHubAndRecordType(UUID userId, String hub, String recordType);
}
