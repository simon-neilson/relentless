package app.relentless.logging;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** An activity on a day: steps, a session, sport or physical work (FR-ACT-01, FR-ACT-02). */
@Entity
@Table(name = "activity_entry")
class ActivityEntry extends AbstractEntity {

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
        }
    }

    @Column(nullable = false)
    private UUID userId;

    @Column(nullable = false)
    private LocalDate occurredOn;

    private Instant occurredAt;

    @Column(nullable = false)
    private String type;

    @Column(nullable = false)
    private String description;

    private BigDecimal durationMin;
    private Integer steps;
    private BigDecimal distanceKm;
    private BigDecimal activeKcal;
    private UUID activityItemId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private EntrySource source;

    private String sourceApp;
    private String sourceDevice;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Provenance provenance;

    @Column(nullable = false)
    private BigDecimal confidence;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false, columnDefinition = "text[]")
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
