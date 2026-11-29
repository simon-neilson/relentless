package app.relentless.logging;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface OverrideRepository extends JpaRepository<EntryOverride, UUID> {

    Optional<EntryOverride> findByIdAndUserId(UUID id, UUID userId);

    List<EntryOverride> findByUserIdAndDateBetweenAndDeletedAtIsNullOrderByCreatedAtAsc(
            UUID userId, LocalDate from, LocalDate to);

    List<EntryOverride> findByUserIdOrderByCreatedAtAsc(UUID userId);

    /** The entries excluded by an override that stands. */
    @Query(
            "select o.targetEntryId from EntryOverride o where o.userId = :userId and o.mode = app.relentless.logging.OverrideMode.EXCLUDE"
                    + " and o.targetEntryId is not null and o.deletedAt is null")
    Set<UUID> excludedEntryIds(@Param("userId") UUID userId);
}
