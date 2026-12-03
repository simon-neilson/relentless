package app.relentless.money;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneyAccountRepository extends JpaRepository<MoneyAccount, UUID> {

    List<MoneyAccount> findByUserIdOrderByCreatedAt(UUID userId);

    Optional<MoneyAccount> findByIdAndUserId(UUID id, UUID userId);
}
