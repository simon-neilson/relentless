package app.relentless.logging;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/** A measurement type's definition as it stood at one version (FR-MEAS-05). Never changed once written. */
@Entity
@Table(name = "measurement_type_version")
class MeasurementTypeVersion extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID typeId;

    @Column(nullable = false)
    private int version;

    // Encrypted with the person's key (SPEC FR-KEY-01).

    @Sealed("measurement_type_version.def_what")
    @Column(nullable = false, updatable = false)
    private String defWhat;

    @Sealed("measurement_type_version.def_how")
    @Column(nullable = false, updatable = false)
    private String defHow;

    @Sealed("measurement_type_version.def_timing")
    @Column(nullable = false, updatable = false)
    private String defTiming;

    @Sealed("measurement_type_version.def_equipment")
    @Column(nullable = false, updatable = false)
    private String defEquipment;

    @Column(nullable = false)
    private boolean equivalentToPrevious;

    @Column(nullable = false)
    private Instant changedAt;

    protected MeasurementTypeVersion() {}

    MeasurementTypeVersion(
            UUID id,
            UUID userId,
            UUID typeId,
            int version,
            MeasurementType.Definition definition,
            boolean equivalentToPrevious,
            Instant changedAt) {
        super(id);
        this.userId = userId;
        this.typeId = typeId;
        this.version = version;
        this.defWhat = definition.what();
        this.defHow = definition.how();
        this.defTiming = definition.timing();
        this.defEquipment = definition.equipment();
        this.equivalentToPrevious = equivalentToPrevious;
        this.changedAt = changedAt;
    }

    UUID getTypeId() {
        return typeId;
    }

    int getVersion() {
        return version;
    }

    MeasurementType.Definition getDefinition() {
        return new MeasurementType.Definition(defWhat, defHow, defTiming, defEquipment);
    }

    boolean isEquivalentToPrevious() {
        return equivalentToPrevious;
    }

    Instant getChangedAt() {
        return changedAt;
    }
}
