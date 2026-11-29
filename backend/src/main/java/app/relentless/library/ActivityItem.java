package app.relentless.library;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** A habitual activity with a typical active-calorie burn (FR-ACT-04). */
@Entity
@Table(name = "activity_item")
class ActivityItem extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> aliases;

    @Column(nullable = false)
    private String type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ActivityBasis basis;

    @Column(nullable = false)
    private BigDecimal typicalActiveKcal;

    private BigDecimal typicalDurationMin;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LearnedFrom learnedFrom;

    @Column(nullable = false)
    private int samples;

    @Column(nullable = false)
    private int useCount;

    private Instant lastUsedAt;
    private Instant archivedAt;

    protected ActivityItem() {}

    ActivityItem(UUID id, UUID userId, LibraryApi.ActivityItemInput in, LearnedFrom learnedFrom) {
        super(id);
        this.userId = userId;
        set(in);
        this.learnedFrom = learnedFrom;
        this.samples = 1;
    }

    void set(LibraryApi.ActivityItemInput in) {
        name = in.name().strip();
        aliases = new ArrayList<>(Library.cleanAliases(in.aliases()));
        type = in.type();
        basis = in.basis();
        typicalActiveKcal = in.typicalActiveKcal().setScale(1, RoundingMode.HALF_UP);
        typicalDurationMin = in.typicalDurationMin();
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

    void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }
}
