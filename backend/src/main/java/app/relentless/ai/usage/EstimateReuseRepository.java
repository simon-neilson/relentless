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

    /** Per calendar month in a timezone, and per task: how many reuses. */
    @Query(nativeQuery = true, value = """
            select to_char(r.at at time zone :zone, 'YYYY-MM') as month, r.task as task, count(*) as reuses
            from estimate_reuse r
            where r.user_id = :userId
            group by 1, 2
            """)
    List<MonthTask> byMonthAndTask(@Param("userId") UUID userId, @Param("zone") String zone);

    interface MonthTask {
        String getMonth();

        String getTask();

        Number getReuses();
    }
}
