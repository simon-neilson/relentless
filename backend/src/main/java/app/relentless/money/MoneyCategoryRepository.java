package app.relentless.money;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyCategoryRepository extends JpaRepository<MoneyCategory, UUID> {

    List<MoneyCategory> findByUserIdOrderByPosition(UUID userId);

    Optional<MoneyCategory> findByIdAndUserId(UUID id, UUID userId);
}
