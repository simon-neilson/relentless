package app.relentless.sync;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

    private @Nullable Short minBpm;

    private @Nullable BigDecimal avgBpm;

    private @Nullable Short maxBpm;

    private @Nullable Short restingBpm;

    @Column(nullable = false)
    private int samplesCount;

    private @Nullable Instant lastSampleAt;

    protected HrDaily() {}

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
        this.avgBpm = avgBpm;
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
