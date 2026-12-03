package app.relentless.money;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** A person's money settings (FR-MON-01, FR-MON-10, FR-MON-15). None of it is a money value. */
@Entity
@Table(name = "money_settings")
class MoneySettings {

    @Id
    private UUID userId;

    @Column(nullable = false)
    private boolean enabled;

    @Column(nullable = false)
    private short monthStartDay;

    @Column(nullable = false)
    private boolean coachCanSee;

    @Column(nullable = false)
    private String homeCurrency;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    protected MoneySettings() {}

    MoneySettings(UUID userId) {
        this.userId = userId;
        this.enabled = false;
        this.monthStartDay = 1;
        this.coachCanSee = true;
        this.homeCurrency = "AUD";
    }

    UUID getUserId() {
        return userId;
    }

    boolean isEnabled() {
        return enabled;
    }

    int getMonthStartDay() {
        return monthStartDay;
    }

    boolean isCoachCanSee() {
        return coachCanSee;
    }

    String getHomeCurrency() {
        return homeCurrency;
    }

    void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    void setMonthStartDay(int day) {
        this.monthStartDay = (short) day;
    }

    void setCoachCanSee(boolean coachCanSee) {
        this.coachCanSee = coachCanSee;
    }

    void setHomeCurrency(String homeCurrency) {
        this.homeCurrency = homeCurrency;
    }
}
