package app.relentless.calendar;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface CalendarFeedRepository extends JpaRepository<CalendarFeed, UUID> {

    List<CalendarFeed> findByUserIdOrderByCreatedAt(UUID userId);
}
