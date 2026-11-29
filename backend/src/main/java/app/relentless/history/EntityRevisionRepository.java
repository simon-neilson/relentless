package app.relentless.history;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface EntityRevisionRepository extends JpaRepository<EntityRevision, UUID> {

    List<EntityRevision> findByUserIdAndChangesetIdOrderBySeqAsc(UUID userId, UUID changesetId);

    List<EntityRevision> findByUserIdAndChangesetIdInOrderBySeqAsc(UUID userId, Collection<UUID> changesetIds);

    List<EntityRevision> findByUserIdOrderByCreatedAtAsc(UUID userId);

    /** Revisions that touched an entity, oldest first. */
    @Query("""
            select r from EntityRevision r, Changeset c
            where r.changesetId = c.id and r.userId = :userId and r.entityType = :type and r.entityId = :id
            order by c.createdAt, r.seq
            """)
    List<EntityRevision> history(@Param("userId") UUID userId, @Param("type") String type, @Param("id") UUID id);

    /** Changesets that touched an entry dated in the range, before or after the change. */
    @Query("""
            select distinct r.changesetId from EntityRevision r
            where r.userId = :userId
              and ((r.occurredOnBefore between :from and :to) or (r.occurredOnAfter between :from and :to))
            """)
    List<UUID> changesetsTouching(
            @Param("userId") UUID userId, @Param("from") LocalDate from, @Param("to") LocalDate to);

    /** The changesets that created these entities, oldest first. */
    @Query("""
            select c from Changeset c
            where c.userId = :userId and c.id in (
              select r.changesetId from EntityRevision r
              where r.userId = :userId and r.entityId in :ids and r.before is null)
            order by c.createdAt
            """)
    List<Changeset> creating(@Param("userId") UUID userId, @Param("ids") Collection<UUID> ids);
}
