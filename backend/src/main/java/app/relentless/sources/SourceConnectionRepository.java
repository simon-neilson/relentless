package app.relentless.sources;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SourceConnectionRepository extends JpaRepository<SourceConnection, UUID> {

    List<SourceConnection> findByUserId(UUID userId);

    Optional<SourceConnection> findByUserIdAndSource(UUID userId, String source);
}
