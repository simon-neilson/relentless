package app.relentless.sync;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/** A day's steps hour by hour, from Health Connect's hourly totals (FR-DEV-02). */
@Entity
@Table(name = "steps_by_hour")
public class StepsByHour extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate date;

    /** JSON: 24 totals from local midnight. */
    @Sealed("steps_by_hour.hours")
    private String hours;

    protected StepsByHour() {}

    /** What the database checked before the hours were encrypted (FR-KEY-01): 24 of them. */
    @PrePersist
    @PreUpdate
    void checkValues() {
        String json = ValueChecks.required("hours", hours).strip();
        if (!json.startsWith("[") || !json.endsWith("]") || json.split(",", -1).length != 24) {
            throw new IllegalArgumentException("A day's steps by hour must be a list of 24 totals");
        }
    }

    StepsByHour(UUID userId, LocalDate date) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.date = date;
    }

    void setHours(String hoursJson) {
        this.hours = hoursJson;
    }

    public UUID getUserId() {
        return userId;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getHours() {
        return hours;
    }
}
