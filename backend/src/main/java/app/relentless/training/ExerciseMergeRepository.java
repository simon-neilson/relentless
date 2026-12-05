package app.relentless.training;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ExerciseMergeRepository extends JpaRepository<ExerciseMerge, UUID> {

    Optional<ExerciseMerge> findByIdAndUserId(UUID id, UUID userId);
}
