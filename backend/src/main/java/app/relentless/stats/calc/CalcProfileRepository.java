package app.relentless.stats.calc;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CalcProfileRepository extends JpaRepository<CalcProfile, UUID> {

    List<CalcProfile> findByUserIdOrderByLastUsedAtDesc(UUID userId);

    Optional<CalcProfile> findByUserIdAndParamsHash(UUID userId, String paramsHash);

    Optional<CalcProfile> findByIdAndUserId(UUID id, UUID userId);
}
