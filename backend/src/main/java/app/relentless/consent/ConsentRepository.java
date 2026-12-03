package app.relentless.consent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ConsentRepository extends JpaRepository<Consent, UUID> {

    List<Consent> findByUserIdOrderByGrantedAtAsc(UUID userId);

    Optional<Consent> findFirstByUserIdAndKindOrderByGrantedAtDesc(UUID userId, ConsentKind kind);

    List<Consent> findByUserIdAndShareIdAndWithdrawnAtIsNull(UUID userId, UUID shareId);
}
