package app.relentless.drafts;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface DraftItemRepository extends JpaRepository<DraftItem, UUID> {

    List<DraftItem> findByUserIdAndDraftIdOrderByOccurredOnAscPositionAsc(UUID userId, UUID draftId);

    List<DraftItem> findByUserIdAndDraftIdIn(UUID userId, Collection<UUID> draftIds);

    /** Source references already saved, or waiting in an open draft, so an import isn't loaded twice. */
    @Query("""
            select i.sourceRef from DraftItem i, Draft d
            where i.draftId = d.id and i.userId = :userId and i.sourceRef in :refs
              and (i.status = app.relentless.drafts.DraftItemStatus.COMMITTED
                   or (d.status = app.relentless.drafts.DraftStatus.OPEN
                       and i.status <> app.relentless.drafts.DraftItemStatus.EXCLUDED))
            """)
    List<String> knownSourceRefs(@Param("userId") UUID userId, @Param("refs") Collection<String> refs);
}
