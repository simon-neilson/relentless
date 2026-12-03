package app.relentless.money;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyBudgetRepository extends JpaRepository<MoneyBudget, UUID> {

    List<MoneyBudget> findByUserIdOrderByCreatedAt(UUID userId);

    Optional<MoneyBudget> findByIdAndUserId(UUID id, UUID userId);
}
