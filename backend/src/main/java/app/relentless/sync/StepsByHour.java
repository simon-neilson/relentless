package app.relentless.sync;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A day's steps hour by hour, from Health Connect's hourly totals (FR-DEV-02). */
@Entity
@Table(name = "steps_by_hour")
public class StepsByHour extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate date;

    /** JSON: 24 totals from local midnight. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String hours;

    protected StepsByHour() {}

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
