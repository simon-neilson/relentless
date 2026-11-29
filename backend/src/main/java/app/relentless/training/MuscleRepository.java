package app.relentless.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MuscleRepository extends JpaRepository<Muscle, UUID> {

    /** The system's muscles and the user's own; row-level security hides everyone else's. */
    List<Muscle> findAllByOrderByOrdAscNameAsc();

    long countByUserId(UUID userId);
}
