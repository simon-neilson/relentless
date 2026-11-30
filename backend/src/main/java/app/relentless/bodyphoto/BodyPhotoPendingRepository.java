package app.relentless.bodyphoto;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface BodyPhotoPendingRepository extends JpaRepository<BodyPhotoPending, UUID> {

    Optional<BodyPhotoPending> findByIdAndUserId(UUID id, UUID userId);

    @Modifying
    @Query("delete from BodyPhotoPending p where p.userId = :userId and p.expiresAt < :now")
    int deleteExpired(@Param("userId") UUID userId, @Param("now") Instant now);

    @Modifying
    @Query("delete from BodyPhotoPending p where p.userId = :userId")
    int deleteAllForUser(@Param("userId") UUID userId);
}
