package app.relentless.logging;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MeasurementTypeVersionRepository extends JpaRepository<MeasurementTypeVersion, UUID> {
    List<MeasurementTypeVersion> findByUserIdAndTypeIdOrderByVersionDesc(UUID userId, UUID typeId);

    List<MeasurementTypeVersion> findByUserId(UUID userId);
}
