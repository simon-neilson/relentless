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

interface MeasurementRepository extends JpaRepository<Measurement, UUID> {
    Optional<Measurement> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select e from Measurement e where e.userId = :userId and e.occurredOn between :from and :to
            and (:deleted = true or e.deletedAt is null) order by e.occurredOn, e.occurredAt nulls last, e.createdAt
            """)
    List<Measurement> findInRange(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("deleted") boolean includeDeleted);

    /** Live measurements of one type dated in a range, in time order: a far smaller read than every type. */
    @Query("""
            select e from Measurement e where e.userId = :userId and e.typeId = :typeId
            and e.occurredOn between :from and :to and e.deletedAt is null
            order by e.occurredOn, e.occurredAt nulls last, e.createdAt
            """)
    List<Measurement> findOfTypeInRange(
            @Param("userId") UUID userId,
            @Param("typeId") UUID typeId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to);

    /**
     * How many live measurements of each type the user logged themselves in a range, from the
     * sources given: {@code [typeId, count]} rows. Reads no values, so it stays small.
     */
    @Query("""
            select e.typeId, count(e) from Measurement e where e.userId = :userId
            and e.occurredOn between :from and :to and e.deletedAt is null and e.source in :sources
            group by e.typeId
            """)
    List<Object[]> countByTypeInRange(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("sources") Collection<EntrySource> sources);

    List<Measurement> findByUserIdAndIdIn(UUID userId, Collection<UUID> ids);

    List<Measurement> findByUserId(UUID userId);

    /** When the user first recorded one, deleted or not; null if they never have. */
    @Query("select min(e.createdAt) from Measurement e where e.userId = :userId")
    Instant firstCreatedAt(@Param("userId") UUID userId);

    boolean existsByUserIdAndTypeId(UUID userId, UUID typeId);
}
