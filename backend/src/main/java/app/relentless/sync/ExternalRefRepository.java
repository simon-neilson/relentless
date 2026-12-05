package app.relentless.sync;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface ExternalRefRepository extends JpaRepository<ExternalRef, UUID> {

    Optional<ExternalRef> findByUserIdAndSourceAndExternalId(UUID userId, String source, String externalId);

    List<ExternalRef> findByUserIdAndSourceAndExternalIdIn(UUID userId, String source, Collection<String> externalIds);

    /** From every source: a day's totals have the same ids in each hub (FR-DEV-12). */
    List<ExternalRef> findByUserIdAndExternalIdIn(UUID userId, Collection<String> externalIds);

    List<ExternalRef> findByUserIdAndEntityIdInAndLink(UUID userId, Collection<UUID> entityIds, RefLink link);

    /** Records of a type that overlap [from, to) at all. */
    List<ExternalRef> findByUserIdAndRecordTypeAndRecordStartAtBeforeAndRecordEndAtAfter(
            UUID userId, String recordType, Instant to, Instant from);

    /** Records of a type, made into one kind of thing and linked one of these ways, taken in [from, to]. */
    List<ExternalRef> findByUserIdAndRecordTypeAndEntityTypeAndLinkInAndRecordStartAtBetween(
            UUID userId, String recordType, String entityType, Collection<RefLink> links, Instant from, Instant to);

    /** Records of a type, made into one kind of thing and linked one of these ways, overlapping (from, to). */
    List<ExternalRef> findByUserIdAndRecordTypeAndEntityTypeAndLinkInAndRecordStartAtBeforeAndRecordEndAtAfter(
            UUID userId, String recordType, String entityType, Collection<RefLink> links, Instant to, Instant from);

    List<ExternalRef> findByUserIdOrderByRecordTypeAscRecordStartAtAsc(UUID userId);

    List<ExternalRef> findByUserIdAndSourceOrderByRecordTypeAscRecordStartAtAsc(UUID userId, String source);

    /** Per type: how many records, how many since a time, and when the newest ended. */
    @Query("""
            select r.recordType as recordType, count(r) as total,
                   sum(case when r.recordStartAt >= :since then 1 else 0 end) as recent,
                   max(r.recordEndAt) as newest
            from ExternalRef r where r.userId = :userId group by r.recordType
            """)
    List<TypeCounts> countsByType(UUID userId, Instant since);

    /**
     * Per type, its rhythm for learning when it's gone quiet (FR-DEV-07): over the window up to its
     * newest record, how many days had data (UTC days) and the seconds from the first record in the
     * window to the newest.
     */
    @Query(nativeQuery = true, value = """
            select r.record_type as recordType,
                   count(distinct (r.record_start_at at time zone 'UTC')::date) as days,
                   cast(extract(epoch from (n.newest - min(r.record_start_at))) as bigint) as spanSeconds
            from external_ref r
            join (select record_type, max(record_end_at) as newest
                  from external_ref where user_id = :userId group by record_type) n
              on n.record_type = r.record_type
            where r.user_id = :userId
              and r.record_start_at >= n.newest - make_interval(days => :windowDays)
            group by r.record_type, n.newest
            """)
    List<TypeRhythm> rhythmByType(UUID userId, int windowDays);

    interface TypeRhythm {
        String getRecordType();

        Number getDays();

        Number getSpanSeconds();
    }

    /**
     * Per type, each device and app that sent records ending since a time, with when its first
     * started and its newest ended in that time (FR-DEV-07), as epoch seconds.
     */
    @Query(nativeQuery = true, value = """
            select record_type as recordType, device as device, data_origin as app,
                   cast(extract(epoch from min(record_start_at)) as bigint) as firstEpochSeconds,
                   cast(extract(epoch from max(record_end_at)) as bigint) as lastEpochSeconds
            from external_ref
            where user_id = :userId and record_end_at >= :since
            group by record_type, device, data_origin
            """)
    List<TypeSourceRow> sourcesByType(UUID userId, Instant since);

    interface TypeSourceRow {
        String getRecordType();

        @Nullable
        String getDevice();

        @Nullable
        String getApp();

        Number getFirstEpochSeconds();

        Number getLastEpochSeconds();
    }

    interface TypeCounts {
        String getRecordType();

        long getTotal();

        Long getRecent();

        Instant getNewest();
    }
}
