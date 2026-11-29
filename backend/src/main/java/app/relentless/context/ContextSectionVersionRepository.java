package app.relentless.context;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ContextSectionVersionRepository extends JpaRepository<ContextSectionVersion, UUID> {

    List<ContextSectionVersion> findBySectionIdAndUserIdOrderByVersionDesc(UUID sectionId, UUID userId);

    Optional<ContextSectionVersion> findBySectionIdAndUserIdAndVersion(UUID sectionId, UUID userId, int version);

    boolean existsBySectionId(UUID sectionId);

    List<ContextSectionVersion> findByUserIdOrderBySectionIdAscVersionAsc(UUID userId);
}
