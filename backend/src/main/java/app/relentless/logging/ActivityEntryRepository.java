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

interface ActivityEntryRepository extends JpaRepository<ActivityEntry, UUID> {
    Optional<ActivityEntry> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select e from ActivityEntry e where e.userId = :userId and e.occurredOn between :from and :to
            and (:deleted = true or e.deletedAt is null) order by e.occurredOn, e.occurredAt nulls last, e.createdAt
            """)
    List<ActivityEntry> findInRange(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("deleted") boolean includeDeleted);

    /**
     * The figures a day's effective steps and active calories need, for each live activity in a
     * range: id, day, source, steps, active calories, session type id and type, in that order. Far less to read than the
     * entries themselves, and the engine asks for the whole history on most screens.
     */
    @Query("""
            select e.id, e.occurredOn, e.source, e.steps, e.activeKcal, e.sessionTypeId, e.type
            from ActivityEntry e
            where e.userId = :userId and e.occurredOn between :from and :to and e.deletedAt is null
            """)
    List<Object[]> figuresInRange(
            @Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** The days in a range with any live activity. */
    @Query("""
            select distinct e.occurredOn from ActivityEntry e
            where e.userId = :userId and e.occurredOn between :from and :to and e.deletedAt is null
            """)
    List<LocalDate> daysWithEntries(
            @Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    List<ActivityEntry> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<ActivityEntry> findByUserId(UUID userId);

    /** When the user first recorded one, deleted or not; null if they never have. */
    @Query("select min(e.createdAt) from ActivityEntry e where e.userId = :userId")
    Instant firstCreatedAt(@Param("userId") UUID userId);
}
