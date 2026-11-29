package app.relentless.context.targets;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DerivedTargetRepository extends JpaRepository<DerivedTarget, UUID> {

    List<DerivedTarget> findByUserIdOrderByCreatedAtAscIdAsc(UUID userId);

    List<DerivedTarget> findBySectionIdAndUserIdOrderByCreatedAtAscIdAsc(UUID sectionId, UUID userId);

    Optional<DerivedTarget> findByIdAndUserId(UUID id, UUID userId);

    long countBySectionId(UUID sectionId);
}
