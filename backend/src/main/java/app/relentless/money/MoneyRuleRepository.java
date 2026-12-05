package app.relentless.money;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyRuleRepository extends JpaRepository<MoneyRule, UUID> {

    List<MoneyRule> findByUserIdOrderByPosition(UUID userId);

    Optional<MoneyRule> findByIdAndUserId(UUID id, UUID userId);
}
