package app.relentless.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ExerciseMergeItemRepository extends JpaRepository<ExerciseMergeItem, UUID> {

    List<ExerciseMergeItem> findByMergeId(UUID mergeId);
}
