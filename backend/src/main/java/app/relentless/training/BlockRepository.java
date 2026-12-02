package app.relentless.training;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

interface BlockRepository extends JpaRepository<Block, UUID> {

    List<Block> findByUserIdOrderByCreatedAtDesc(UUID userId);

    Optional<Block> findByIdAndUserId(UUID id, UUID userId);

    Optional<Block> findByUserIdAndStatus(UUID userId, BlockStatus status);

    long countByUserId(UUID userId);

    @Query("select t from SessionTemplate t where t.id = ?1 and t.userId = ?2")
    Optional<SessionTemplate> template(UUID id, UUID userId);
}
