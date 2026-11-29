package app.relentless.context.upload;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ContextUploadRepository extends JpaRepository<ContextUpload, UUID> {

    Optional<ContextUpload> findByIdAndUserId(UUID id, UUID userId);

    List<ContextUpload> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, ContextUpload.Status status);

    List<ContextUpload> findByUserIdOrderByCreatedAtAsc(UUID userId);
}
