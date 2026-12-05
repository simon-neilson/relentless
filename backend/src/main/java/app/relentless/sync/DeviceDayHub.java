package app.relentless.sync;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One hub's own totals for a day (FR-DEV-12), kept so the day's single device entry can be worked
 * out again, as the larger of the hubs', whenever either hub's change or one is disconnected.
 */
@Entity
@Table(name = "device_day_hub")
public class DeviceDayHub extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    /** {@link Hub#id()}. */
    @Column(nullable = false)
    private String hub;

    @Column(nullable = false)
    private LocalDate date;

    /** JSON of {@link HubDay}, sealed with the person's key. */
    @Sealed("device_day_hub.totals")
    @Column(nullable = false)
    private String totals;

    protected DeviceDayHub() {}

    DeviceDayHub(UUID userId, Hub hub, LocalDate date) {
        super(UUID.randomUUID());
        this.userId = userId;
        this.hub = hub.id();
        this.date = date;
    }

    public UUID getUserId() {
        return userId;
    }

    String getHub() {
        return hub;
    }

    LocalDate getDate() {
        return date;
    }

    String getTotals() {
        return totals;
    }

    void setTotals(String totalsJson) {
        this.totals = totalsJson;
    }
}
