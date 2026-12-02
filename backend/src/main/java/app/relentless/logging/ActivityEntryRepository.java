package app.relentless.logging;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    List<ActivityEntry> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<ActivityEntry> findByUserId(UUID userId);

    /** Gives the entry its session type, or none to find it from its word (FR-TRN-39). */
    @Modifying(flushAutomatically = true)
    @Query(nativeQuery = true, value = """
            update activity_entry set session_type_id = :type where id = :id and user_id = :userId
            """)
    int setSessionType(@Param("userId") UUID userId, @Param("id") UUID id, @Param("type") UUID type);

    /** When the user first recorded one, deleted or not; null if they never have. */
    @Query("select min(e.createdAt) from ActivityEntry e where e.userId = :userId")
    Instant firstCreatedAt(@Param("userId") UUID userId);
}
