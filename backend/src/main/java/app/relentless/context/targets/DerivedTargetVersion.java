package app.relentless.context.targets;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A derived target as it stood at one version (FR-CTX-06). Never changed once written. */
@Entity
@Table(name = "derived_target_version")
public class DerivedTargetVersion extends AbstractEntity {

    @Column(nullable = false, updatable = false)
    private UUID userId;

    @Column(nullable = false, updatable = false)
    private UUID targetId;

    @Column(nullable = false, updatable = false)
    private int version;

    @Sealed("derived_target_version.name")
    @Column(updatable = false)
    private String name;

    @Sealed("derived_target_version.rationale")
    @Column(updatable = false)
    private String rationale;

    @Column(nullable = false, updatable = false)
    private boolean textEncrypted;

    @Sealed("derived_target_version.metric")
    @Column(updatable = false)
    private String metric;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TargetComparator comparator;

    @Sealed("derived_target_version.value")
    @Column(updatable = false)
    private BigDecimal value;

    @Sealed("derived_target_version.value_high")
    @Column(updatable = false)
    private BigDecimal valueHigh;

    @Sealed("derived_target_version.unit")
    @Column(updatable = false)
    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TargetCadence cadence;

    @Column(updatable = false)
    private LocalDate validFrom;

    @Column(updatable = false)
    private LocalDate validTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TargetStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TargetOrigin changedBy;

    @Column(nullable = false, updatable = false)
    private Instant changedAt;

    /** The goal's plan and milestones at this version, as JSON (FR-GOAL-18); null for none. */
    @Sealed("derived_target_version.milestones")
    @Column(updatable = false)
    private String milestones;

    protected DerivedTargetVersion() {}

    private DerivedTargetVersion(UUID id) {
        super(id);
    }

    /** A copy of the target as it is now, text as stored. */
    static DerivedTargetVersion of(DerivedTarget target, TargetOrigin changedBy, Instant changedAt) {
        DerivedTargetVersion copy = new DerivedTargetVersion(UUID.randomUUID());
        copy.userId = target.getUserId();
        copy.targetId = target.getId();
        copy.version = target.getVersion();
        copy.name = target.getName();
        copy.rationale = target.getRationale();
        copy.textEncrypted = target.isTextEncrypted();
        copy.metric = target.getMetric();
        copy.comparator = target.getComparator();
        copy.value = target.getValue();
        copy.valueHigh = target.getValueHigh();
        copy.unit = target.getUnit();
        copy.cadence = target.getCadence();
        copy.validFrom = target.getValidFrom();
        copy.validTo = target.getValidTo();
        copy.status = target.getStatus();
        copy.changedBy = changedBy;
        copy.changedAt = changedAt;
        return copy;
    }

    /** As {@link #of}, with the goal's plan and milestones as they now stand. */
    static DerivedTargetVersion of(DerivedTarget target, TargetOrigin changedBy, Instant changedAt, String milestones) {
        DerivedTargetVersion copy = of(target, changedBy, changedAt);
        copy.milestones = milestones;
        return copy;
    }

    public String getMilestones() {
        return milestones;
    }

    public UUID getTargetId() {
        return targetId;
    }

    public int getVersion() {
        return version;
    }

    public String getName() {
        return name;
    }

    public String getRationale() {
        return rationale;
    }

    public boolean isTextEncrypted() {
        return textEncrypted;
    }

    public String getMetric() {
        return metric;
    }

    public TargetComparator getComparator() {
        return comparator;
    }

    public BigDecimal getValue() {
        return value;
    }

    public BigDecimal getValueHigh() {
        return valueHigh;
    }

    public String getUnit() {
        return unit;
    }

    public TargetCadence getCadence() {
        return cadence;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public TargetStatus getStatus() {
        return status;
    }

    public TargetOrigin getChangedBy() {
        return changedBy;
    }

    public Instant getChangedAt() {
        return changedAt;
    }
}
