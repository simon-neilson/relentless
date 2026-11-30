package app.relentless.context.targets;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A measurable target a context section implies (FR-CTX-06). {@code version} goes up by one with
 * every change, and each version is kept in {@link DerivedTargetVersion}.
 */
@Entity
@Table(name = "derived_target")
public class DerivedTarget extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID sectionId;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String rationale;

    /** True when {@link #name} and {@link #rationale} hold ciphertext from the field cipher. */
    @Column(nullable = false)
    private boolean textEncrypted;

    @Column(nullable = false)
    private String metric;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TargetComparator comparator;

    @Column(nullable = false)
    private BigDecimal value;

    private BigDecimal valueHigh;

    @Column(nullable = false)
    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TargetCadence cadence;

    private LocalDate validFrom;

    private LocalDate validTo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TargetStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TargetOrigin origin;

    @Column(nullable = false)
    private int sourceVersion;

    @Column(nullable = false)
    private int version;

    /** The user's priority order (FR-GOAL-02): lower first, null after. Not versioned. */
    private Integer priority;

    /** Whether the goal shows on Today (FR-GOAL-05). Not versioned. */
    @Column(nullable = false)
    private boolean showOnToday = true;

    protected DerivedTarget() {}

    DerivedTarget(UUID id, UUID userId, UUID sectionId, TargetOrigin origin, TargetStatus status, int sourceVersion) {
        super(id);
        this.userId = userId;
        this.sectionId = sectionId;
        this.origin = origin;
        this.status = status;
        this.sourceVersion = sourceVersion;
        this.version = 1;
    }

    /** @param storedName the name as it is stored: ciphertext when {@code encrypted}, as is the rationale */
    void setText(String storedName, String storedRationale, boolean encrypted) {
        this.name = storedName;
        this.rationale = storedRationale;
        this.textEncrypted = encrypted;
    }

    void setMeasure(
            String metric,
            TargetComparator comparator,
            BigDecimal value,
            BigDecimal valueHigh,
            String unit,
            TargetCadence cadence) {
        this.metric = metric;
        this.comparator = comparator;
        this.value = value;
        this.valueHigh = valueHigh;
        this.unit = unit;
        this.cadence = cadence;
    }

    void setValidity(LocalDate from, LocalDate to) {
        this.validFrom = from;
        this.validTo = to;
    }

    void setStatus(TargetStatus status) {
        this.status = status;
    }

    void setSourceVersion(int sourceVersion) {
        this.sourceVersion = sourceVersion;
    }

    void setPlace(Integer priority, boolean showOnToday) {
        this.priority = priority;
        this.showOnToday = showOnToday;
    }

    void nextVersion() {
        this.version++;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getSectionId() {
        return sectionId;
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

    public TargetOrigin getOrigin() {
        return origin;
    }

    public int getSourceVersion() {
        return sourceVersion;
    }

    public int getVersion() {
        return version;
    }

    public Integer getPriority() {
        return priority;
    }

    public boolean isShowOnToday() {
        return showOnToday;
    }
}
