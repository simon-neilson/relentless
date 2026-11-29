package app.relentless.training;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PersonalRecordRepository extends JpaRepository<PersonalRecord, UUID> {

    List<PersonalRecord> findBySessionId(UUID sessionId);

    List<PersonalRecord> findByUserIdAndExerciseIdOrderByAchievedAtDesc(UUID userId, UUID exerciseId);

    void deleteBySessionId(UUID sessionId);
}
