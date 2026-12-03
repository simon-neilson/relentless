package app.relentless.ownai;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface OwnAiConnectionRepository extends JpaRepository<OwnAiConnection, UUID> {

    Optional<OwnAiConnection> findByUserId(UUID userId);
}
