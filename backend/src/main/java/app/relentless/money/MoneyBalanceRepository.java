package app.relentless.money;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyBalanceRepository extends JpaRepository<MoneyBalance, UUID> {

    List<MoneyBalance> findByUserIdOrderByOnDate(UUID userId);
}
