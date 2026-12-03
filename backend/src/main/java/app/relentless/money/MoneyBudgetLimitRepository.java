package app.relentless.money;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyBudgetLimitRepository extends JpaRepository<MoneyBudgetLimit, UUID> {

    List<MoneyBudgetLimit> findByBudgetIdOrderByPosition(UUID budgetId);

    List<MoneyBudgetLimit> findByUserIdOrderByPosition(UUID userId);
}
