package app.relentless.sync;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

// INTEGRATION(M6): provide stats MetricProviders for heart.min, heart.avg, heart.max, heart.resting and
// sleep.duration, reading DeviceSummaryService.dailyBound, for the sleep and heart rate charts (FR-TRD-02).
interface HrDailyRepository extends JpaRepository<HrDaily, UUID> {

    Optional<HrDaily> findByUserIdAndDate(UUID userId, LocalDate date);

    List<HrDaily> findByUserIdOrderByDateAsc(UUID userId);

    List<HrDaily> findByUserIdAndDateBetweenOrderByDateAsc(UUID userId, LocalDate from, LocalDate to);

    long countByUserIdAndSamplesCountGreaterThan(UUID userId, int samples);

    long countByUserIdAndSamplesCountGreaterThanAndDateGreaterThanEqual(UUID userId, int samples, LocalDate since);

    @Query("select max(h.lastSampleAt) from HrDaily h where h.userId = :userId")
    Optional<Instant> newestSample(UUID userId);

    @Modifying
    @Query("delete from HrDaily h where h.userId = :userId")
    int deleteAllOf(UUID userId);
}
