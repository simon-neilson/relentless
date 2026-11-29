package app.relentless.context.targets;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DerivedTargetVersionRepository extends JpaRepository<DerivedTargetVersion, UUID> {

    List<DerivedTargetVersion> findByTargetIdAndUserIdOrderByVersionDesc(UUID targetId, UUID userId);

    List<DerivedTargetVersion> findByUserIdOrderByTargetIdAscVersionAsc(UUID userId);
}
