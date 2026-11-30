package app.relentless.ai;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ConversationRepository extends JpaRepository<Conversation, UUID> {

    Optional<Conversation> findByIdAndUserId(UUID id, UUID userId);

    List<Conversation> findByUserIdAndTaskAndDayAndStatusNotOrderByCreatedAtDesc(
            UUID userId, String task, LocalDate day, Conversation.Status status);

    List<Conversation> findByUserIdOrderByCreatedAtAsc(UUID userId);

    List<Conversation> findByUserIdAndDayAndTaskInOrderByCreatedAtAsc(
            UUID userId, LocalDate day, java.util.Collection<String> tasks);
}
