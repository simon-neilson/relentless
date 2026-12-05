package app.relentless.money;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyTransactionRepository extends JpaRepository<MoneyTransaction, UUID> {

    Optional<MoneyTransaction> findByIdAndUserId(UUID id, UUID userId);

    List<MoneyTransaction> findByUserIdAndOccurredOnBetweenAndDeletedAtIsNull(
            UUID userId, LocalDate from, LocalDate to);

    List<MoneyTransaction> findByUserIdAndOccurredOnLessThanEqualAndDeletedAtIsNull(UUID userId, LocalDate to);

    List<MoneyTransaction> findByUserId(UUID userId);

    List<MoneyTransaction> findByUserIdAndAccountIdAndDeletedAtIsNull(UUID userId, UUID accountId);
}
