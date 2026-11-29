package app.relentless.sync;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface StepsByHourRepository extends JpaRepository<StepsByHour, UUID> {

    Optional<StepsByHour> findByUserIdAndDate(UUID userId, LocalDate date);

    List<StepsByHour> findByUserIdAndDateBetweenOrderByDateAsc(UUID userId, LocalDate from, LocalDate to);

    List<StepsByHour> findByUserIdOrderByDateAsc(UUID userId);

    @Modifying
    @Query("delete from StepsByHour s where s.userId = :userId")
    int deleteAllOf(UUID userId);
}
