package app.relentless.logging;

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
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** One of a user's measurement types, with its current definition (FR-MEAS-01, FR-MEAS-04). */
@Entity
@Table(name = "measurement_type")
class MeasurementType extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private String key;

    // Encrypted with the person's key (SPEC FR-KEY-01). The key is the type's id and stays
    // readable; a type the person makes gets a random one, so it doesn't show the name.

    @Sealed("measurement_type.label")
    @Column(nullable = false)
    private String label;

    @Sealed("measurement_type.unit")
    @Column(nullable = false)
    private String unit;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ValueKind valueKind;

    @Sealed("measurement_type.aliases")
    @Column(nullable = false)
    private List<String> aliases;

    @Column(nullable = false)
    private boolean sensitive;

    @Column(nullable = false)
    private boolean seeded;

    @Sealed("measurement_type.def_what")
    @Column(nullable = false)
    private String defWhat;

    @Sealed("measurement_type.def_how")
    @Column(nullable = false)
    private String defHow;

    @Sealed("measurement_type.def_timing")
    @Column(nullable = false)
    private String defTiming;

    @Sealed("measurement_type.def_equipment")
    @Column(nullable = false)
    private String defEquipment;

    @Column(nullable = false)
    private int definitionVersion;

    private Instant definitionConfirmedAt;
    private Instant archivedAt;

    protected MeasurementType() {}

    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("label", label, 1, 60);
        ValueChecks.text("unit", unit, 0, 20);
        for (String part : new String[] {defWhat, defHow, defTiming, defEquipment}) {
            ValueChecks.text("definition", part, 0, 500);
        }
    }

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
