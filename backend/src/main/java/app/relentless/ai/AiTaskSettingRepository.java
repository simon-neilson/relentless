package app.relentless.ai;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AiTaskSettingRepository extends JpaRepository<AiTaskSetting, UUID> {

    Optional<AiTaskSetting> findByUserIdAndTask(UUID userId, String task);

    List<AiTaskSetting> findByUserId(UUID userId);
}
