package app.relentless.sync;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** A day's heart rate, summarised on the phone, plus that day's resting heart rate. */
@Entity
@Table(name = "hr_daily")
public class HrDaily extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate date;

    @Sealed("hr_daily.min_bpm")
    private @Nullable Short minBpm;

    @Sealed("hr_daily.avg_bpm")
    private @Nullable BigDecimal avgBpm;

    @Sealed("hr_daily.max_bpm")
    private @Nullable Short maxBpm;

    @Sealed("hr_daily.resting_bpm")
    private @Nullable Short restingBpm;

    @Sealed("hr_daily.samples_count")
    private Integer samplesCount = 0;

    private @Nullable Instant lastSampleAt;

    protected HrDaily() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.between("lowest heart rate", minBpm == null ? null : minBpm.intValue(), 20, 260);
        ValueChecks.between("average heart rate", avgBpm, 20, 260);
        ValueChecks.between("highest heart rate", maxBpm == null ? null : maxBpm.intValue(), 20, 260);
        ValueChecks.between("resting heart rate", restingBpm == null ? null : restingBpm.intValue(), 20, 260);
        ValueChecks.atLeast("heart rate samples", ValueChecks.required("heart rate samples", samplesCount), 0);
    }

    HrDaily(UUID userId, LocalDate date) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.date = date;
    }

    void setSummary(
            @Nullable Short minBpm,
            @Nullable BigDecimal avgBpm,
            @Nullable Short maxBpm,
            int samplesCount,
            @Nullable Instant lastSampleAt) {
        this.minBpm = minBpm;
        this.avgBpm = ValueChecks.scaled(avgBpm, 1);
        this.maxBpm = maxBpm;
        this.samplesCount = samplesCount;
        this.lastSampleAt = lastSampleAt;
    }

    void setRestingBpm(@Nullable Short restingBpm) {
        this.restingBpm = restingBpm;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getDate() {
        return date;
    }

    public @Nullable Short getMinBpm() {
        return minBpm;
    }

    public @Nullable BigDecimal getAvgBpm() {
        return avgBpm;
    }

    public @Nullable Short getMaxBpm() {
        return maxBpm;
    }

    public @Nullable Short getRestingBpm() {
        return restingBpm;
    }

    public int getSamplesCount() {
        return samplesCount;
    }

    public @Nullable Instant getLastSampleAt() {
        return lastSampleAt;
    }
}
