package app.relentless.keys;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface KeyApprovalRepository extends JpaRepository<KeyApproval, UUID> {

    List<KeyApproval> findByUserId(UUID userId);

    Optional<KeyApproval> findByIdAndUserId(UUID id, UUID userId);
}
