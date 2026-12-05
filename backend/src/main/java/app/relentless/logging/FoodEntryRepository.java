package app.relentless.logging;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface FoodEntryRepository extends JpaRepository<FoodEntry, UUID> {
    Optional<FoodEntry> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select e from FoodEntry e where e.userId = :userId and e.occurredOn between :from and :to
            and (:deleted = true or e.deletedAt is null) order by e.occurredOn, e.occurredAt nulls last, e.createdAt
            """)
    List<FoodEntry> findInRange(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("deleted") boolean includeDeleted);

    /**
     * For each day in a range with live food: the day, how many entries, and how many of them are
     * of the given provenance. A day's status needs only these, not the entries themselves.
     */
    @Query("""
            select e.occurredOn, count(e), sum(case when e.provenance = :provenance then 1 else 0 end)
            from FoodEntry e where e.userId = :userId and e.occurredOn between :from and :to and e.deletedAt is null
            group by e.occurredOn
            """)
    List<Object[]> countsByDay(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("provenance") Provenance provenance);

    List<FoodEntry> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<FoodEntry> findByUserId(UUID userId);

    /** When the user first recorded one, deleted or not; null if they never have. */
    @Query("select min(e.createdAt) from FoodEntry e where e.userId = :userId")
    Instant firstCreatedAt(@Param("userId") UUID userId);
}
