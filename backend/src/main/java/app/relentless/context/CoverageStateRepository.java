package app.relentless.context;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CoverageStateRepository extends JpaRepository<CoverageState, UUID> {

    List<CoverageState> findByUserId(UUID userId);

    List<CoverageState> findBySectionIdAndUserId(UUID sectionId, UUID userId);

    Optional<CoverageState> findBySectionIdAndUserIdAndItemKey(UUID sectionId, UUID userId, String itemKey);
}
