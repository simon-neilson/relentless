package app.relentless.money;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyImportRepository extends JpaRepository<MoneyImport, UUID> {

    Optional<MoneyImport> findByIdAndUserId(UUID id, UUID userId);

    List<MoneyImport> findByUserIdOrderByCreatedAtDesc(UUID userId);

    List<MoneyImport> findByUserIdAndStatusAndCreatedAtBefore(UUID userId, MoneyImport.Status status, Instant before);
}
