package app.relentless.ai;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ConversationMessageRepository extends JpaRepository<ConversationMessage, UUID> {

    List<ConversationMessage> findByUserIdAndConversationIdOrderBySeqAsc(UUID userId, UUID conversationId);

    long countByUserIdAndConversationId(UUID userId, UUID conversationId);

    boolean existsByIdAndUserId(UUID id, UUID userId);
}
