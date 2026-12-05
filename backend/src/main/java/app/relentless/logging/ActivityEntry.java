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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/** An activity on a day: steps, a session, sport or physical work (FR-ACT-01, FR-ACT-02). */
@Entity
@Table(name = "activity_entry")
class ActivityEntry extends AbstractEntity {

    /**
     * Raised by the database on every change (FR-SYNC-02), and read back after each write, so a change
     * made from an older copy can be refused (FR-SYNC-05). The history doesn't keep it.
     */
    @Generated(event = {EventType.INSERT, EventType.UPDATE})
    @Column(insertable = false, updatable = false)
    private long version;

    /** Everything about the entry that the history keeps (FR-HIST-01). */
    record State(
            LocalDate occurredOn,
            Instant occurredAt,
            String type,
            String description,
            BigDecimal durationMin,
            Integer steps,
            BigDecimal distanceKm,
            BigDecimal activeKcal,
            UUID activityItemId,
            EntrySource source,
            String sourceApp,
            String sourceDevice,
            Provenance provenance,
            BigDecimal confidence,
            List<String> assumptions,
            UUID conversationId,
            Instant deletedAt) {

        State {
            durationMin = Numbers.scale(durationMin, 1);
            distanceKm = Numbers.scale(distanceKm, 3);
            activeKcal = Numbers.scale(activeKcal, 1);
            confidence = Numbers.scale(confidence, 2);
            assumptions = assumptions == null ? List.of() : List.copyOf(assumptions);
            if (type == null || !TYPE.matcher(type).matches()) {
                throw new IllegalArgumentException("An activity's type is a key of lower-case letters, digits and _");
            }
            ValueChecks.text("description", description, 1, EntriesApi.MAX_DESCRIPTION);
            ValueChecks.atLeast("duration", durationMin, 0);
            ValueChecks.atLeast("steps", steps == null ? null : BigDecimal.valueOf(steps), 0);
            ValueChecks.atLeast("distance", distanceKm, 0);
            ValueChecks.atLeast("active kcal", activeKcal, 0);
            ValueChecks.text("source app", sourceApp, 0, 100);
            ValueChecks.text("source device", sourceDevice, 0, 100);
            ValueChecks.between("confidence", ValueChecks.required("confidence", confidence), 0, 1);
        }

        private static final Pattern TYPE = Pattern.compile("[a-z][a-z0-9_]{0,39}");
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate occurredOn;

    private Instant occurredAt;

    // What was done and how much are health values, encrypted with the person's key (FR-KEY-01).
    // The database can't check them any more, so State does.

    @Sealed("activity_entry.type")
    @Column(nullable = false)
    private String type;

    @Sealed("activity_entry.description")
    @Column(nullable = false)
    private String description;

    @Sealed("activity_entry.duration_min")
    private BigDecimal durationMin;

    @Sealed("activity_entry.steps")
    private Integer steps;

    @Sealed("activity_entry.distance_km")
    private BigDecimal distanceKm;

    @Sealed("activity_entry.active_kcal")
    private BigDecimal activeKcal;

    private UUID activityItemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EntrySource source;

    @Sealed("activity_entry.source_app")
    private String sourceApp;

    @Sealed("activity_entry.source_device")
    private String sourceDevice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provenance provenance;

    @Sealed("activity_entry.confidence")
    @Column(nullable = false)
    private BigDecimal confidence;

    @Sealed("activity_entry.assumptions")
    @Column(nullable = false)
    private List<String> assumptions;

    private UUID conversationId;
    private Instant deletedAt;

    /**
     * The session type it was given, or null to find it from its word (FR-TRN-39). Not part of the
     * history: a type is picked or mapped, never typed with the entry.
     */
    private UUID sessionTypeId;

    protected ActivityEntry() {}

    UUID sessionTypeId() {
        return sessionTypeId;
    }

    /** Gives it a session type, or none to find its type from its word (FR-TRN-39). */
    void sessionTypeId(UUID sessionTypeId) {
        this.sessionTypeId = sessionTypeId;
    }

    ActivityEntry(UUID id, UUID userId, State state) {
        super(id);
        this.userId = userId;
        apply(state);
    }

    State state() {
        return new State(
                occurredOn,
                occurredAt,
                type,
                description,
                durationMin,
                steps,
                distanceKm,
                activeKcal,
                activityItemId,
                source,
                sourceApp,
                sourceDevice,
                provenance,
                confidence,
                assumptions,
                conversationId,
                deletedAt);
    }

    void apply(State s) {
        occurredOn = s.occurredOn();
        occurredAt = s.occurredAt();
        type = s.type();
        description = s.description();
        durationMin = s.durationMin();
        steps = s.steps();
        distanceKm = s.distanceKm();
        activeKcal = s.activeKcal();
        activityItemId = s.activityItemId();
        source = s.source();
        sourceApp = s.sourceApp();
        sourceDevice = s.sourceDevice();
        provenance = s.provenance();
        confidence = s.confidence();
        assumptions = new ArrayList<>(s.assumptions());
        conversationId = s.conversationId();
        deletedAt = s.deletedAt();
    }

    UUID getUserId() {
        return userId;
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
