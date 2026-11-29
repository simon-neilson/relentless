package app.relentless.drafts;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DraftRepository extends JpaRepository<Draft, UUID> {

    Optional<Draft> findByIdAndUserId(UUID id, UUID userId);

    List<Draft> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, DraftStatus status);

    List<Draft> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
