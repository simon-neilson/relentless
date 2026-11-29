package app.relentless.imports;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ImportJobRepository extends JpaRepository<ImportJob, UUID> {

    Optional<ImportJob> findByIdAndUserId(UUID id, UUID userId);

    Optional<ImportJob> findByUserIdAndSha256(UUID userId, String sha256);

    Optional<ImportJob> findByUserIdAndConversationId(UUID userId, UUID conversationId);

    List<ImportJob> findByUserIdOrderByCreatedAtDesc(UUID userId);
}
