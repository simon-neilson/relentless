package app.relentless.coach.usage;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface UsageEntryRepository extends JpaRepository<UsageEntry, UUID> {

    @Query("select coalesce(sum(e.estCostAud), 0) from UsageEntry e"
            + " where e.userId = :userId and e.at >= :from and e.at < :to")
    BigDecimal sumCost(UUID userId, Instant from, Instant to);

    List<UsageEntry> findByUserIdAndAtGreaterThanEqualAndAtLessThanOrderByAtAsc(UUID userId, Instant from, Instant to);

    List<UsageEntry> findByUserIdOrderByAtAsc(UUID userId);
}
