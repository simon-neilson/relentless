package app.relentless.library;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A habitual activity with a typical active-calorie burn (FR-ACT-04). */
@Entity
@Table(name = "activity_item")
class ActivityItem extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01); checkValues checks what the database did.

    @Sealed("activity_item.name")
    @Column(nullable = false)
    private String name;

    @Sealed("activity_item.aliases")
    @Column(nullable = false)
    private List<String> aliases;

    @Sealed("activity_item.type")
    @Column(nullable = false)
    private String type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActivityBasis basis;

    @Sealed("activity_item.typical_active_kcal")
    @Column(nullable = false)
    private BigDecimal typicalActiveKcal;

    @Sealed("activity_item.typical_duration_min")
    private BigDecimal typicalDurationMin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LearnedFrom learnedFrom;

    @Sealed("activity_item.samples")
    @Column(nullable = false)
    private Integer samples;

    @Sealed("activity_item.use_count")
    @Column(nullable = false)
    private Integer useCount = 0;

    private Instant lastUsedAt;
    private Instant archivedAt;

    /**
     * Raised by every change a person makes to it, and by archiving, never by logging it (FR-SYNC-02):
     * a change from an older copy is refused (FR-SYNC-05).
     */
    @Column(nullable = false)
    private long version;

    protected ActivityItem() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 120);
        if (type == null || !type.matches("[a-z][a-z0-9_]{0,39}")) {
            throw new IllegalArgumentException("An activity's type must be a lower-case key");
        }
        ValueChecks.required("typical burn", typicalActiveKcal);
        ValueChecks.atLeast("typical burn", typicalActiveKcal, 0);
        ValueChecks.above("typical duration", typicalDurationMin, 0);
        ValueChecks.atLeast("samples", samples, 0);
        ValueChecks.atLeast("use count", useCount, 0);
    }

    ActivityItem(UUID id, UUID userId, LibraryApi.ActivityItemInput in, LearnedFrom learnedFrom) {
        super(id);
        this.userId = userId;
        set(in);
        this.learnedFrom = learnedFrom;
        this.samples = 1;
    }

    void set(LibraryApi.ActivityItemInput in) {
        version++;
        name = in.name().strip();
        aliases = new ArrayList<>(Library.cleanAliases(in.aliases()));
        type = in.type();
        basis = in.basis();
        typicalActiveKcal = in.typicalActiveKcal().setScale(1, RoundingMode.HALF_UP);
        typicalDurationMin = ValueChecks.scaled(in.typicalDurationMin(), 1);
    }

    void edited(LibraryApi.ActivityItemInput in) {
        set(in);
        learnedFrom = LearnedFrom.EDITED;
        samples = 1;
    }

    /**
     * Learns from one more observation, as a running mean in the item's basis. Watch data beats
     * confirmed estimates: the first device observation replaces what came before.
     */
    void observe(BigDecimal activeKcal, BigDecimal durationMin, boolean fromDevice) {
        version++;
        BigDecimal value = basis == ActivityBasis.PER_HOUR
                ? (durationMin == null || durationMin.signum() == 0
                        ? null
                        : activeKcal.multiply(BigDecimal.valueOf(60)).divide(durationMin, MathContext.DECIMAL64))
                : activeKcal;
        if (value == null) {
            return;
        }
        if (fromDevice && learnedFrom != LearnedFrom.DEVICE) {
            learnedFrom = LearnedFrom.DEVICE;
            samples = 0;
        } else if (!fromDevice && learnedFrom == LearnedFrom.DEVICE) {
            return;
        } else if (learnedFrom == LearnedFrom.EDITED) {
            learnedFrom = LearnedFrom.CONFIRMED;
        }
        BigDecimal total =
                typicalActiveKcal.multiply(BigDecimal.valueOf(samples)).add(value);
        samples++;
        typicalActiveKcal = total.divide(BigDecimal.valueOf(samples), 1, RoundingMode.HALF_UP);
        if (durationMin != null && basis == ActivityBasis.PER_SESSION) {
            typicalDurationMin = durationMin.setScale(1, RoundingMode.HALF_UP);
        }
    }

    void used(Instant at) {
        useCount++;
        lastUsedAt = at;
    }

    String getName() {
        return name;
    }

    List<String> getAliases() {
        return aliases;
    }

    String getType() {
        return type;
    }

    ActivityBasis getBasis() {
        return basis;
    }

    BigDecimal getTypicalActiveKcal() {
        return typicalActiveKcal;
    }

    BigDecimal getTypicalDurationMin() {
        return typicalDurationMin;
    }

    LearnedFrom getLearnedFrom() {
        return learnedFrom;
    }

    int getSamples() {
        return samples;
    }

    int getUseCount() {
        return useCount;
    }

    Instant getLastUsedAt() {
        return lastUsedAt;
    }

    Instant getArchivedAt() {
        return archivedAt;
    }

    long getVersion() {
        return version;
    }

    void setArchivedAt(Instant archivedAt) {
        version++;
        this.archivedAt = archivedAt;
    }
}
