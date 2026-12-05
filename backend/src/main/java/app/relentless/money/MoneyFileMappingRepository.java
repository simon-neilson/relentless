package app.relentless.money;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyFileMappingRepository extends JpaRepository<MoneyFileMapping, UUID> {

    Optional<MoneyFileMapping> findByUserIdAndSignature(UUID userId, String signature);

    List<MoneyFileMapping> findByUserId(UUID userId);
}
