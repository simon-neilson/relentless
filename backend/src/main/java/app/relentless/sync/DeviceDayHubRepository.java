package app.relentless.sync;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DeviceDayHubRepository extends JpaRepository<DeviceDayHub, UUID> {

    List<DeviceDayHub> findByUserIdAndDate(UUID userId, LocalDate date);

    Optional<DeviceDayHub> findByUserIdAndHubAndDate(UUID userId, String hub, LocalDate date);

    List<DeviceDayHub> findByUserIdAndHub(UUID userId, String hub);

    List<DeviceDayHub> findByUserIdOrderByDateAscHubAsc(UUID userId);
}
