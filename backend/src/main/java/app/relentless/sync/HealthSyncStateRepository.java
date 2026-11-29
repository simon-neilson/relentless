package app.relentless.sync;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface HealthSyncStateRepository extends JpaRepository<HealthSyncState, UUID> {

    List<HealthSyncState> findByUserId(UUID userId);

    Optional<HealthSyncState> findByUserIdAndRecordType(UUID userId, String recordType);
}
