package app.relentless.bodyphoto;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface KeptBodyPhotoAnalysisRepository extends JpaRepository<KeptBodyPhotoAnalysis, UUID> {

    Optional<KeptBodyPhotoAnalysis> findByUserIdAndPhotoIdAndEarlierId(UUID userId, UUID photoId, UUID earlierId);

    Optional<KeptBodyPhotoAnalysis> findByUserIdAndPhotoIdAndEarlierIdIsNull(UUID userId, UUID photoId);

    /** The analysis of a photo against an earlier one, or on its own when {@code earlierId} is null. */
    default Optional<KeptBodyPhotoAnalysis> findPair(UUID userId, UUID photoId, UUID earlierId) {
        return earlierId == null
                ? findByUserIdAndPhotoIdAndEarlierIdIsNull(userId, photoId)
                : findByUserIdAndPhotoIdAndEarlierId(userId, photoId, earlierId);
    }

    List<KeptBodyPhotoAnalysis> findByUserId(UUID userId);

    /** Erases every analysis that read this photo, when its image is erased for good. */
    @Modifying
    @Query("delete from KeptBodyPhotoAnalysis a where a.userId = :userId"
            + " and (a.photoId = :photoId or a.earlierId = :photoId)")
    int deleteForPhoto(@Param("userId") UUID userId, @Param("photoId") UUID photoId);

    @Modifying
    @Query("delete from KeptBodyPhotoAnalysis a where a.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
