package app.relentless.logging;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface DayRepository extends JpaRepository<Day, UUID> {
    Optional<Day> findByUserIdAndDate(UUID userId, LocalDate date);

    List<Day> findByUserIdAndDateBetween(UUID userId, LocalDate from, LocalDate to);

    List<Day> findByUserId(UUID userId);
}
