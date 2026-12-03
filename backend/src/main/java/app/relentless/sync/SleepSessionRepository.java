package app.relentless.sync;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface SleepSessionRepository extends JpaRepository<SleepSession, UUID> {

    Optional<SleepSession> findByIdAndUserId(UUID id, UUID userId);

    List<SleepSession> findByUserIdOrderByStartAtAsc(UUID userId);

    /** One hub's sleep: {@code source} is {@link Hub#id()}. */
    List<SleepSession> findByUserIdAndSourceOrderByStartAtAsc(UUID userId, String source);

    List<SleepSession> findByUserIdAndOccurredOnBetweenOrderByStartAtAsc(UUID userId, LocalDate from, LocalDate to);

    @Modifying
    @Query("delete from SleepSession s where s.userId = :userId")
    int deleteAllOf(UUID userId);
}
