package app.relentless.calendar;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface ComingUpItemRepository extends JpaRepository<ComingUpItem, UUID> {

    List<ComingUpItem> findByFeedId(UUID feedId);

    List<ComingUpItem> findByUserIdAndStartsOnBetweenOrderByStartsOnAscStartsAtAsc(
            UUID userId, LocalDate from, LocalDate to);

    List<ComingUpItem> findByUserIdOrderByStartsOn(UUID userId);
}
