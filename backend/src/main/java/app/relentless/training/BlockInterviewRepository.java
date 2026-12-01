package app.relentless.training;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface BlockInterviewRepository extends JpaRepository<BlockInterview, UUID> {

    Optional<BlockInterview> findByIdAndUserId(UUID id, UUID userId);

    List<BlockInterview> findByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, BlockInterview.Status status);

    List<BlockInterview> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
