package app.relentless.ai.usage;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UsageLedgerRepository extends JpaRepository<UsageLedgerEntry, UUID> {

    @Query("select coalesce(sum(e.estCostAud), 0) from UsageLedgerEntry e where e.userId = :userId and e.at >= :from")
    BigDecimal costSince(@Param("userId") UUID userId, @Param("from") Instant from);

    /** Per task, on Relentless's AI only: calls, mean latency, cost, escalated calls, estimates reused. */
    @Query("""
            select e.task, count(e), avg(e.latencyMs), sum(e.estCostAud),
                   sum(case when e.escalated = true then 1 else 0 end), sum(e.estimatesReused)
            from UsageLedgerEntry e
            where e.userId = :userId and e.at >= :from and e.at < :to and e.model not like 'own:%'
            group by e.task order by e.task
            """)
    List<Object[]> byTask(@Param("userId") UUID userId, @Param("from") Instant from, @Param("to") Instant to);

    /** One task's calls ever on Relentless's AI: count, mean tokens of every kind per call, mean cost per call. */
    @Query("""
            select count(e), avg(e.inputTokens + e.outputTokens + e.cacheReadTokens + e.cacheWriteTokens),
                   avg(e.estCostAud)
            from UsageLedgerEntry e
            where e.userId = :userId and e.task = :task and e.model not like 'own:%'
            """)
    List<Object[]> perCall(@Param("userId") UUID userId, @Param("task") String task);

    List<UsageLedgerEntry> findByUserIdOrderByAtAsc(UUID userId);

    /** Calls on the person's own AI (SPEC FR-OWN-09), per model as recorded: calls and tokens. */
    @Query("""
            select e.model, count(e), sum(e.inputTokens), sum(e.outputTokens)
            from UsageLedgerEntry e
            where e.userId = :userId and e.at >= :from and e.at < :to and e.model like 'own:%'
            group by e.model order by count(e) desc, e.model
            """)
    List<Object[]> ownAi(@Param("userId") UUID userId, @Param("from") Instant from, @Param("to") Instant to);

    /** Per calendar month in a timezone, and per task, on Relentless's AI only: calls, cost, estimates reused. */
    @Query(nativeQuery = true, value = """
            select to_char(e.at at time zone :zone, 'YYYY-MM') as month, e.task as task,
                   count(*) as calls, sum(e.est_cost_aud) as costAud, sum(e.estimates_reused) as reused
            from usage_ledger e
            where e.user_id = :userId and e.model not like 'own:%'
            group by 1, 2
            """)
    List<MonthTask> byMonthAndTask(@Param("userId") UUID userId, @Param("zone") String zone);

    interface MonthTask {
        String getMonth();

        String getTask();

        Number getCalls();

        BigDecimal getCostAud();

        Number getReused();
    }
}
