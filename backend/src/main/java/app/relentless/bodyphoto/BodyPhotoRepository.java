package app.relentless.bodyphoto;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BodyPhotoRepository extends JpaRepository<BodyPhoto, UUID> {

    Optional<BodyPhoto> findByIdAndUserId(UUID id, UUID userId);

    @Query("""
            select p from BodyPhoto p where p.userId = :userId and p.occurredOn between :from and :to
            and (:deleted = true or p.deletedAt is null) order by p.occurredOn, p.occurredAt nulls last, p.createdAt
            """)
    List<BodyPhoto> findInRange(
            @Param("userId") UUID userId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            @Param("deleted") boolean includeDeleted);

    /** Every live photo, oldest first: comparisons and calibration look across all of them. */
    @Query("""
            select p from BodyPhoto p where p.userId = :userId and p.deletedAt is null
            order by p.occurredOn, p.occurredAt nulls last, p.createdAt
            """)
    List<BodyPhoto> findLive(@Param("userId") UUID userId);

    List<BodyPhoto> findByUserId(UUID userId);
}
