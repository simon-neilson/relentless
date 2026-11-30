package app.relentless.ai.usage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface EstimateReuseRepository extends JpaRepository<EstimateReuse, UUID> {

    /** Per task: how many reuses in [from, to). */
    @Query("""
            select r.task, count(r) from EstimateReuse r
            where r.userId = :userId and r.at >= :from and r.at < :to
            group by r.task
            """)
    List<Object[]> byTask(@Param("userId") UUID userId, @Param("from") Instant from, @Param("to") Instant to);
}
