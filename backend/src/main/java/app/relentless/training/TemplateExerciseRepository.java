package app.relentless.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface TemplateExerciseRepository extends JpaRepository<TemplateExercise, UUID> {

    boolean existsByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    List<TemplateExercise> findByUserIdAndExerciseId(UUID userId, UUID exerciseId);
}
