package app.relentless.money;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyBalanceRepository extends JpaRepository<MoneyBalance, UUID> {

    List<MoneyBalance> findByUserIdOrderByOnDate(UUID userId);

    Optional<MoneyBalance> findByIdAndUserId(UUID id, UUID userId);

    List<MoneyBalance> findByUserIdAndAccountIdAndOnDateAndSource(
            UUID userId, UUID accountId, LocalDate onDate, MoneyBalance.Source source);
}
