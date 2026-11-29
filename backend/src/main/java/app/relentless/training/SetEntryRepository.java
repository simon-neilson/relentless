package app.relentless.training;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface SetEntryRepository extends JpaRepository<SetEntry, UUID> {

    List<SetEntry> findBySessionIdOrderBySetNoAsc(UUID sessionId);

    List<SetEntry> findBySessionIdInOrderBySetNoAsc(Collection<UUID> sessionIds);

    List<SetEntry> findByUserIdAndExerciseId(UUID userId, UUID exerciseId);

    List<SetEntry> findByUserIdAndExerciseIdIn(UUID userId, Collection<UUID> exerciseIds);

    Optional<SetEntry> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndExerciseId(UUID userId, UUID exerciseId);
}
