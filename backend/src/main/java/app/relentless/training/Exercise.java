package app.relentless.training;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
import app.relentless.common.persistence.AbstractEntity;
import app.relentless.sessions.SessionCatalog.SetRecord;
import app.relentless.user.WeightUnit;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An exercise in the user's library (FR-TRN-01). */
@Entity
@Table(name = "exercise")
public class Exercise extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    // Encrypted with the person's key (SPEC FR-KEY-01); checkValues checks what the database did.

    @Sealed("exercise.name")
    @Column(nullable = false)
    private String name;

    @Sealed("exercise.aliases")
    @Column(nullable = false)
    private List<String> aliases = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Equipment equipment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightRule weightRule;

    @Sealed("exercise.base_load")
    private BigDecimal baseLoad;

    @Sealed("exercise.weight_step")
    @Column(nullable = false)
    private BigDecimal weightStep;

    /** Its own unit for weights (FR-TRN-49); null follows the gym-weights default. */
    @Enumerated(EnumType.STRING)
    private WeightUnit weightUnit;

    /** The unit {@link #weightStep} was set in. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightUnit weightStepUnit = WeightUnit.KG;

    /** The unit {@link #baseLoad} was set in. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightUnit baseLoadUnit = WeightUnit.KG;

    /** The bar it's loaded on, for the plate calculator (FR-TRN-20); null until set. */
    @Sealed("exercise.bar_load")
    private BigDecimal barLoad;

    /** The unit {@link #barLoad} was set in. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightUnit barLoadUnit = WeightUnit.KG;

    @Sealed("exercise.default_rest_s")
    @Column(name = "default_rest_s", nullable = false)
    private Integer defaultRestSeconds = 0;

    @Sealed("exercise.notes")
    @Column(nullable = false)
    private String notes = "";

    @Column(nullable = false)
    private boolean reviewed;

    private Instant archivedAt;

    private UUID mergedIntoId;

    /** The starter exercise this one came from or was matched to, if any (FR-TRN-02). */
    @Sealed("exercise.catalog_key")
    private String catalogKey;

    /** What each set records (FR-TRN-40), as lower-case quantity names. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> records = new ArrayList<>(List.of("weight", "reps"));

    /** The unit of a number it records, such as a score or a level; null if none. */
    @Sealed("exercise.unit")
    private String unit;

    /** Its session type, or null for the type everything so far is (FR-TRN-39). */
    private UUID sessionTypeId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "exercise_muscle", joinColumns = @JoinColumn(name = "exercise_id"))
    private Set<ExerciseMuscle> muscles = new HashSet<>();

    protected Exercise() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 80);
        ValueChecks.atLeast("base load", baseLoad, 0);
        if (weightRule == WeightRule.BASE_PLUS) {
            ValueChecks.required("base load", baseLoad);
        }
        ValueChecks.required("weight step", weightStep);
        ValueChecks.above("weight step", weightStep, 0);
        ValueChecks.between("default rest", defaultRestSeconds, 0, 900);
        ValueChecks.text("notes", notes, 0, 1000);
        if (catalogKey != null && !catalogKey.matches("[a-z][a-z0-9_]{0,59}")) {
            throw new IllegalArgumentException("An exercise's starter key must be a lower-case key");
        }
        ValueChecks.text("unit", unit, 0, 20);
    }

    Exercise(UUID id, UUID userId) {
        super(id);
        this.userId = userId;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getName() {
        return name;
    }

    public List<String> getAliases() {
        return List.copyOf(aliases);
    }

    public Equipment getEquipment() {
        return equipment;
    }

    public WeightRule getWeightRule() {
        return weightRule;
    }

    /** The fixed base, in the unit it was set in ({@link #getBaseLoadUnit()}). */
    public BigDecimal getBaseLoad() {
        return baseLoad;
    }

    public WeightUnit getBaseLoadUnit() {
        return baseLoadUnit;
    }

    /** The step, in the unit it was set in ({@link #getWeightStepUnit()}). */
    public BigDecimal getWeightStep() {
        return weightStep;
    }

    public WeightUnit getWeightStepUnit() {
        return weightStepUnit;
    }

    /** Its own unit, or null when it follows the gym-weights default (FR-TRN-49). */
    public WeightUnit getWeightUnit() {
        return weightUnit;
    }

    /** The unit its weights are in: its own, else {@code gymDefault}. */
    public WeightUnit unit(WeightUnit gymDefault) {
        return weightUnit != null ? weightUnit : gymDefault;
    }

    /** The step in {@code unit}: the usual step there when it was set in the other one. */
    public BigDecimal stepIn(WeightUnit unit) {
        return unit.step(weightStep, weightStepUnit);
    }

    /** The fixed base in {@code unit}, to 2 places; null without one. */
    public BigDecimal baseLoadIn(WeightUnit unit) {
        return unit.from(baseLoad, baseLoadUnit, 2);
    }

    /** The bar in {@code unit}, to 2 places; null until it's set (FR-TRN-20). */
    public BigDecimal barLoadIn(WeightUnit unit) {
        return unit.from(barLoad, barLoadUnit, 2);
    }

    public int getDefaultRestSeconds() {
        return defaultRestSeconds;
    }

    public String getNotes() {
        return notes;
    }

    public boolean isReviewed() {
        return reviewed;
    }

    public Instant getArchivedAt() {
        return archivedAt;
    }

    public boolean isArchived() {
        return archivedAt != null;
    }

    public UUID getMergedIntoId() {
        return mergedIntoId;
    }

    /** What each set records (FR-TRN-40), in a fixed order. */
    public List<SetRecord> getRecords() {
        return SetRecords.parse(records);
    }

    /** Whether its sets are weight and reps: the block grid, reports, records and progression cover only these. */
    public boolean isWeightAndReps() {
        return SetRecords.weightAndReps(getRecords());
    }

    public String getUnit() {
        return unit;
    }

    public UUID getSessionTypeId() {
        return sessionTypeId;
    }

    void setRecords(List<SetRecord> records, String unit) {
        this.records = new ArrayList<>(SetRecords.names(records));
        this.unit = records.contains(SetRecord.NUMBER) ? unit : null;
    }

    void setSessionTypeId(UUID sessionTypeId) {
        this.sessionTypeId = sessionTypeId;
    }

    public String getCatalogKey() {
        return catalogKey;
    }

    public Set<ExerciseMuscle> getMuscles() {
        return Set.copyOf(muscles);
    }

    void setName(String name) {
        this.name = name;
    }

    void setAliases(List<String> aliases) {
        this.aliases = new ArrayList<>(aliases);
    }

    void setEquipment(Equipment equipment) {
        this.equipment = equipment;
    }

    /** The rule, with the fixed base in {@code unit} when the rule has one. */
    void setWeightRule(WeightRule weightRule, BigDecimal baseLoad, WeightUnit unit) {
        this.weightRule = weightRule;
        this.baseLoad = weightRule == WeightRule.BASE_PLUS ? ValueChecks.scaled(baseLoad, 2) : null;
        this.baseLoadUnit = unit;
    }

    /** The bar it's loaded on, in {@code unit}; null forgets it (FR-TRN-20). */
    void setBarLoad(BigDecimal barLoad, WeightUnit unit) {
        this.barLoad = ValueChecks.scaled(barLoad, 2);
        this.barLoadUnit = unit;
    }

    /** The rule, with a fixed base in kg (the starter library's and the coach's are). */
    void setWeightRule(WeightRule weightRule, BigDecimal baseLoadKg) {
        setWeightRule(weightRule, baseLoadKg, WeightUnit.KG);
    }

    /** A step in kg (the starter library's and the coach's are). */
    void setWeightStep(BigDecimal weightStepKg) {
        setWeightStep(weightStepKg, WeightUnit.KG);
    }

    void setWeightStep(BigDecimal weightStep, WeightUnit unit) {
        this.weightStep = ValueChecks.scaled(weightStep, 2);
        this.weightStepUnit = unit;
    }

    void setWeightUnit(WeightUnit weightUnit) {
        this.weightUnit = weightUnit;
    }

    void setDefaultRestSeconds(int defaultRestSeconds) {
        this.defaultRestSeconds = defaultRestSeconds;
    }

    void setNotes(String notes) {
        this.notes = notes;
    }

    void setReviewed(boolean reviewed) {
        this.reviewed = reviewed;
    }

    void setCatalogKey(String catalogKey) {
        this.catalogKey = catalogKey;
    }

    void setMuscles(Set<ExerciseMuscle> muscles) {
        this.muscles.clear();
        this.muscles.addAll(muscles);
    }

    void archive(Instant at) {
        if (archivedAt == null) {
            archivedAt = at;
        }
    }

    void restore() {
        archivedAt = null;
        mergedIntoId = null;
    }

    void mergeInto(UUID targetId, Instant at) {
        mergedIntoId = targetId;
        archive(at);
    }

    /**
     * The counted load for an entered weight under this exercise's rule (FR-TRN-22), all in kg: the
     * fixed base is converted from the unit it was set in.
     */
    public BigDecimal counted(BigDecimal enteredKg, BigDecimal bodyweightKg) {
        return weightRule.counted(enteredKg, bodyweightKg, baseLoadUnit.toKg(baseLoad));
    }
}
