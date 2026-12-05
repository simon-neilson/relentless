package app.relentless.money;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface BankFeedAccountRepository extends JpaRepository<BankFeedAccount, UUID> {

    List<BankFeedAccount> findByUserId(UUID userId);

    List<BankFeedAccount> findByConnectionId(UUID connectionId);
}
