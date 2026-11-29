package app.relentless.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MuscleGroupRepository extends JpaRepository<MuscleGroup, UUID> {

    /** The system's groups and the user's own; row-level security hides everyone else's. */
    List<MuscleGroup> findAllByOrderByOrdAscNameAsc();
}
