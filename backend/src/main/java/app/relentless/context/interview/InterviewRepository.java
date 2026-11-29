package app.relentless.context.interview;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface InterviewRepository extends JpaRepository<Interview, UUID> {

    Optional<Interview> findByIdAndUserId(UUID id, UUID userId);

    List<Interview> findByUserIdAndStatusInOrderByUpdatedAtDesc(UUID userId, Collection<InterviewStatus> statuses);

    List<Interview> findBySectionIdAndUserIdAndStatusIn(
            UUID sectionId, UUID userId, Collection<InterviewStatus> statuses);

    List<Interview> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
