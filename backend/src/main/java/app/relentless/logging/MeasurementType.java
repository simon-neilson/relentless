package app.relentless.logging;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** One of a user's measurement types, with its current definition (FR-MEAS-01, FR-MEAS-04). */
@Entity
@Table(name = "measurement_type")
class MeasurementType extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String key;

    @Column(nullable = false)
    private String label;

    @Column(nullable = false)
    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ValueKind valueKind;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
    private List<String> aliases;

    @Column(nullable = false)
    private boolean sensitive;

    @Column(nullable = false)
    private boolean seeded;

    @Column(nullable = false)
    private String defWhat;

    @Column(nullable = false)
    private String defHow;

    @Column(nullable = false)
    private String defTiming;

    @Column(nullable = false)
    private String defEquipment;

    @Column(nullable = false)
    private int definitionVersion;

    private Instant definitionConfirmedAt;
    private Instant archivedAt;

    protected MeasurementType() {}

    MeasurementType(
            UUID id,
            UUID userId,
            String key,
            String label,
            String unit,
            ValueKind valueKind,
            List<String> aliases,
            Definition definition) {
        super(id);
        this.userId = userId;
        this.key = key;
        this.label = label;
        this.unit = unit;
        this.valueKind = valueKind;
        this.aliases = new ArrayList<>(aliases);
        this.definitionVersion = 1;
        setDefinition(definition);
    }

    UUID getUserId() {
        return userId;
    }

    String getKey() {
        return key;
    }

    String getLabel() {
        return label;
    }

    void setLabel(String label) {
        this.label = label;
    }

    String getUnit() {
        return unit;
    }

    ValueKind getValueKind() {
        return valueKind;
    }

    List<String> getAliases() {
        return aliases;
    }

    void setAliases(List<String> aliases) {
        this.aliases = new ArrayList<>(aliases);
    }

    boolean isSensitive() {
        return sensitive;
    }

    boolean isSeeded() {
        return seeded;
    }

    Definition getDefinition() {
        return new Definition(defWhat, defHow, defTiming, defEquipment);
    }

    int getDefinitionVersion() {
        return definitionVersion;
    }

    Instant getDefinitionConfirmedAt() {
        return definitionConfirmedAt;
    }

    Instant getArchivedAt() {
        return archivedAt;
    }

    void setArchivedAt(Instant archivedAt) {
        this.archivedAt = archivedAt;
    }

    /** A new definition starts a new version (FR-MEAS-05). */
    void newDefinition(Definition definition, Instant confirmedAt) {
        setDefinition(definition);
        definitionVersion++;
        definitionConfirmedAt = confirmedAt;
    }

    void confirm(Instant at) {
        definitionConfirmedAt = at;
    }

    private void setDefinition(Definition definition) {
        defWhat = definition.what();
        defHow = definition.how();
        defTiming = definition.timing();
        defEquipment = definition.equipment();
    }

    /** Exactly what a type measures, where and how (FR-MEAS-04). */
    record Definition(String what, String how, String timing, String equipment) {

        Definition {
            what = what == null ? "" : what.strip();
            how = how == null ? "" : how.strip();
            timing = timing == null ? "" : timing.strip();
            equipment = equipment == null ? "" : equipment.strip();
        }
    }
}
