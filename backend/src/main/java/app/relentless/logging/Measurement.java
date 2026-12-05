package app.relentless.logging;

import app.relentless.common.crypto.Sealed;
import app.relentless.common.crypto.ValueChecks;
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
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * A measured value (FR-MEAS-01 to FR-MEAS-05). Values of a sensitive type are encrypted: {@code
 * valueText} holds the ciphertext and the numbers are null.
 */
@Entity
@Table(name = "measurement")
class Measurement extends AbstractEntity {

    /**
     * Raised by the database on every change (FR-SYNC-02), and read back after each write, so a change
     * made from an older copy can be refused (FR-SYNC-05). The history doesn't keep it.
     */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(insertable = false, updatable = false)
    private long version;

    /** Everything about the value that the history keeps, as stored (FR-HIST-01). */
    record State(
            UUID typeId,
            int definitionVersion,
            LocalDate occurredOn,
            Instant occurredAt,
            BigDecimal valueNum,
            BigDecimal valueNum2,
            String valueText,
            boolean valueEncrypted,
            String note,
            EntrySource source,
            String sourceApp,
            String sourceDevice,
            UUID conversationId,
            Instant deletedAt,
            BigDecimal enteredNum,
            String enteredUnit) {

        State {
            valueNum = Numbers.scale(valueNum, 3);
            valueNum2 = Numbers.scale(valueNum2, 3);
            enteredNum = Numbers.scale(enteredNum, 3);
            ValueChecks.text("entered unit", enteredUnit, 0, 8);
            ValueChecks.text("value", valueText, 0, 2000);
            ValueChecks.text("note", note, 0, 500);
            ValueChecks.text("source app", sourceApp, 0, 100);
            ValueChecks.text("source device", sourceDevice, 0, 100);
        }
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private UUID typeId;

    @Column(nullable = false)
    private int definitionVersion;

    @Column(nullable = false)
    private LocalDate occurredOn;

    private Instant occurredAt;

    // The reading itself is a health value, encrypted with the person's key (FR-KEY-01). The
    // database can't check it any more, so State does.

    @Sealed("measurement.value_num")
    private BigDecimal valueNum;

    @Sealed("measurement.value_num2")
    private BigDecimal valueNum2;

    @Sealed("measurement.value_text")
    private String valueText;

    @Column(nullable = false)
    private boolean valueEncrypted;

    @Sealed("measurement.note")
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EntrySource source;

    @Sealed("measurement.source_app")
    private String sourceApp;

    @Sealed("measurement.source_device")
    private String sourceDevice;

    private UUID conversationId;
    private Instant deletedAt;

    // The figure as typed when it was typed in another unit than the type's own, such as a weigh-in
    // in lb (FR-MEAS-02); null otherwise. Kept in the clear only when the value is.
    @Sealed("measurement.entered_num")
    private BigDecimal enteredNum;

    private String enteredUnit;

    protected Measurement() {}

    Measurement(UUID id, UUID userId, State state) {
        super(id);
        this.userId = userId;
        apply(state);
    }

    State state() {
        return new State(
                typeId,
                definitionVersion,
                occurredOn,
                occurredAt,
                valueNum,
                valueNum2,
                valueText,
                valueEncrypted,
                note,
                source,
                sourceApp,
                sourceDevice,
                conversationId,
                deletedAt,
                enteredNum,
                enteredUnit);
    }

    void apply(State s) {
        typeId = s.typeId();
        definitionVersion = s.definitionVersion();
        occurredOn = s.occurredOn();
        occurredAt = s.occurredAt();
        valueNum = s.valueNum();
        valueNum2 = s.valueNum2();
        valueText = s.valueText();
        valueEncrypted = s.valueEncrypted();
        note = s.note();
        source = s.source();
        sourceApp = s.sourceApp();
        sourceDevice = s.sourceDevice();
        conversationId = s.conversationId();
        deletedAt = s.deletedAt();
        enteredNum = s.enteredNum();
        enteredUnit = s.enteredUnit();
    }

    UUID getUserId() {
        return userId;
    }

    UUID getTypeId() {
        return typeId;
    }

    /** The entry's version, which the database raises with every change (FR-SYNC-02). */
    long getVersion() {
        return version;
    }

    boolean isDeleted() {
        return deletedAt != null;
    }

    void markDeleted(Instant at) {
        deletedAt = at;
    }

    void restore() {
        deletedAt = null;
    }
}
