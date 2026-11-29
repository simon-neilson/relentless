package app.relentless.sync;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ExternalRefRepository extends JpaRepository<ExternalRef, UUID> {

    Optional<ExternalRef> findByUserIdAndSourceAndExternalId(UUID userId, String source, String externalId);

    List<ExternalRef> findByUserIdAndSourceAndExternalIdIn(UUID userId, String source, Collection<String> externalIds);

    List<ExternalRef> findByUserIdAndEntityIdInAndLink(UUID userId, Collection<UUID> entityIds, RefLink link);

    /** Records of a type that overlap [from, to) at all. */
    List<ExternalRef> findByUserIdAndRecordTypeAndRecordStartAtBeforeAndRecordEndAtAfter(
            UUID userId, String recordType, Instant to, Instant from);

    List<ExternalRef> findByUserIdOrderByRecordTypeAscRecordStartAtAsc(UUID userId);

    /** Per type: how many records, how many since a time, and when the newest ended. */
    @Query("""
            select r.recordType as recordType, count(r) as total,
                   sum(case when r.recordStartAt >= :since then 1 else 0 end) as recent,
                   max(r.recordEndAt) as newest
            from ExternalRef r where r.userId = :userId group by r.recordType
            """)
    List<TypeCounts> countsByType(UUID userId, Instant since);

    interface TypeCounts {
        String getRecordType();

        long getTotal();

        Long getRecent();

        Instant getNewest();
    }
}
