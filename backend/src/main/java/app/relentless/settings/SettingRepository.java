package app.relentless.settings;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SettingRepository extends JpaRepository<Setting, UUID> {

    List<Setting> findByUserId(UUID userId);

    Optional<Setting> findByUserIdAndKey(UUID userId, String key);
}
