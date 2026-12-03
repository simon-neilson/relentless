package app.relentless.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ExerciseDuplicateDismissalRepository extends JpaRepository<ExerciseDuplicateDismissal, UUID> {

    List<ExerciseDuplicateDismissal> findByUserId(UUID userId);

    boolean existsByUserIdAndGroupKey(UUID userId, String groupKey);
}
