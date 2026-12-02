package app.relentless.training;

import app.relentless.common.persistence.AbstractEntity;
import app.relentless.sessions.SessionCatalog.SetRecord;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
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

    @Column(nullable = false)
    private String name;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> aliases = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Equipment equipment;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightRule weightRule;

    private BigDecimal baseLoad;

    @Column(nullable = false)
    private BigDecimal weightStep;

    @Column(name = "default_rest_s", nullable = false)
    private int defaultRestSeconds;

    @Column(nullable = false)
    private String notes = "";

    @Column(nullable = false)
    private boolean reviewed;

    private Instant archivedAt;

    private UUID mergedIntoId;

    /** The starter exercise this one came from or was matched to, if any (FR-TRN-02). */
    private String catalogKey;

    /** What each set records (FR-TRN-40), as lower-case quantity names. */
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> records = new ArrayList<>(List.of("weight", "reps"));

    /** The unit of a number it records, such as a score or a level; null if none. */
    private String unit;

    /** Its session type, or null for the type everything so far is (FR-TRN-39). */
    private UUID sessionTypeId;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "exercise_muscle", joinColumns = @JoinColumn(name = "exercise_id"))
    private Set<ExerciseMuscle> muscles = new HashSet<>();

    protected Exercise() {}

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

    public BigDecimal getBaseLoad() {
        return baseLoad;
    }

    public BigDecimal getWeightStep() {
        return weightStep;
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

    void setWeightRule(WeightRule weightRule, BigDecimal baseLoad) {
        this.weightRule = weightRule;
        this.baseLoad = weightRule == WeightRule.BASE_PLUS ? baseLoad : null;
    }

    void setWeightStep(BigDecimal weightStep) {
        this.weightStep = weightStep;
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

    /** The counted load for an entered weight under this exercise's rule (FR-TRN-22). */
    public BigDecimal counted(BigDecimal entered, BigDecimal bodyweight) {
        return weightRule.counted(entered, bodyweight, baseLoad);
    }
}
