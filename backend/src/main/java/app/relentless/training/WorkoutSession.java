package app.relentless.training;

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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** One training session, live or finished (FR-TRN-07). */
@Entity
@Table(name = "workout_session")
public class WorkoutSession extends AbstractEntity {

    @Column(nullable = false)
    private UUID userId;

    private UUID blockId;

    private Integer weekNo;

    private UUID sessionTemplateId;

    @Sealed("workout_session.name")
    private String name;

    @Column(nullable = false)
    private Instant startedAt;

    private Instant endedAt;

    @Column(nullable = false)
    private LocalDate occurredOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WorkoutStatus status;

    @Sealed("workout_session.volume")
    private BigDecimal volume;

    private UUID previousSessionId;

    @Sealed("workout_session.previous_volume")
    private BigDecimal previousVolume;

    @Sealed("workout_session.active_kcal")
    private Integer activeKcal;

    @Enumerated(EnumType.STRING)
    private KcalSource kcalSource;

    private UUID activityEntryId;

    /** Its session type, or null for the type every Train session has been so far (FR-TRN-39). */
    /** Its session type (FR-TRN-39): from its template, the person's pick, or what Train always was. */
    private UUID sessionTypeId;

    /**
     * The largest full burn any device measured for the session (its total, else its active kcal);
     * null if none.
     */
    @Sealed("workout_session.watch_kcal")
    private Integer watchKcal;

    /**
     * The Relentless watch app's own measure of the session's burn (FR-WATCH-08): one more device
     * measure, counted in {@link #watchKcal} with the others, never added to them. Kept apart so a
     * device session taken off leaves it.
     */
    @Sealed("workout_session.wear_kcal")
    private Integer wearKcal;

    /** The session's average and highest heart rate, from the watch app (FR-WATCH-08); null without. */
    @Sealed("workout_session.heart_rate_avg")
    private Integer heartRateAvg;

    @Sealed("workout_session.heart_rate_max")
    private Integer heartRateMax;

    /**
     * The coach's estimate of the session's burn that counts (the {@code session_burn} task): its
     * whole burn, resting included, since 1 Dec 2026. Null until made.
     */
    @Sealed("workout_session.coach_kcal")
    private Integer coachKcal;

    /** The coach's estimate of the session's total burn, resting included; null until made. */
    @Sealed("workout_session.coach_total_kcal")
    private Integer coachTotalKcal;

    /** How the coach arrived at it, in a sentence. */
    @Sealed("workout_session.coach_kcal_basis")
    private String coachKcalBasis;

    /** What the coach's estimate was made from, so a matching session can reuse it (D14). */
    @Sealed("workout_session.coach_kcal_signature")
    private String coachKcalSignature;

    @Sealed("workout_session.coach_kcal_context")
    private String coachKcalContext;

    @Sealed("workout_session.coach_kcal_bodyweight")
    private BigDecimal coachKcalBodyweight;

    @Sealed("workout_session.coach_kcal_volume")
    private BigDecimal coachKcalVolume;

    /** The session the estimate was scaled from; null when the coach made it. */
    private UUID coachKcalFrom;

    /** The sets changed since the coach's estimate, so it's asked for again. */
    @Column(nullable = false)
    private boolean kcalStale;

    @Sealed("workout_session.notes")
    private String notes = "";

    protected WorkoutSession() {}

    /** What the database checked before these values were encrypted (FR-KEY-01). */
    @PrePersist
    @PreUpdate
    void checkValues() {
        ValueChecks.text("name", name, 1, 40);
        ValueChecks.atLeast("active kcal", activeKcal, 0);
        ValueChecks.atLeast("watch kcal", watchKcal, 0);
        ValueChecks.atLeast("wear kcal", wearKcal, 0);
        ValueChecks.between("heart rate avg", heartRateAvg, 20, 250);
        ValueChecks.between("heart rate max", heartRateMax, 20, 250);
        ValueChecks.atLeast("coach kcal", coachKcal, 0);
        ValueChecks.atLeast("coach total kcal", coachTotalKcal, 0);
        ValueChecks.text("coach kcal basis", coachKcalBasis, 0, 500);
        ValueChecks.text("coach kcal signature", coachKcalSignature, 0, 4000);
        ValueChecks.text("coach kcal context", coachKcalContext, coachKcalContext == null ? 0 : 64, 64);
        ValueChecks.above("coach kcal bodyweight", coachKcalBodyweight, 0);
        ValueChecks.atLeast("coach kcal volume", coachKcalVolume, 0);
        ValueChecks.text("notes", notes, 0, 1000);
    }

    WorkoutSession(UUID id, UUID userId, String name, Instant startedAt, LocalDate occurredOn) {
        super(id);
        this.userId = userId;
        this.name = name;
        this.startedAt = startedAt;
        this.occurredOn = occurredOn;
        this.status = WorkoutStatus.ACTIVE;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getBlockId() {
        return blockId;
    }

    public Integer getWeekNo() {
        return weekNo;
    }

    public UUID getSessionTemplateId() {
        return sessionTemplateId;
    }

    public String getName() {
        return name;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public Instant getEndedAt() {
        return endedAt;
    }

    public LocalDate getOccurredOn() {
        return occurredOn;
    }

    public WorkoutStatus getStatus() {
        return status;
    }

    public boolean isFinished() {
        return status == WorkoutStatus.FINISHED;
    }

    public BigDecimal getVolume() {
        return volume;
    }

    public UUID getPreviousSessionId() {
        return previousSessionId;
    }

    public BigDecimal getPreviousVolume() {
        return previousVolume;
    }

    public Integer getActiveKcal() {
        return activeKcal;
    }

    public KcalSource getKcalSource() {
        return kcalSource;
    }

    public Integer getWatchKcal() {
        return watchKcal;
    }

    public Integer getWearKcal() {
        return wearKcal;
    }

    public Integer getHeartRateAvg() {
        return heartRateAvg;
    }

    public Integer getHeartRateMax() {
        return heartRateMax;
    }

    public Integer getCoachKcal() {
        return coachKcal;
    }

    public Integer getCoachTotalKcal() {
        return coachTotalKcal;
    }

    public String getCoachKcalBasis() {
        return coachKcalBasis;
    }

    public UUID getCoachKcalFrom() {
        return coachKcalFrom;
    }

    /** What the coach's estimate was made from; null without one. */
    BurnFingerprint coachKcalFingerprint() {
        return coachKcalSignature == null || coachKcalContext == null
                ? null
                : new BurnFingerprint(coachKcalSignature, coachKcalContext, coachKcalBodyweight, coachKcalVolume);
    }

    public boolean isKcalStale() {
        return kcalStale;
    }

    public UUID getActivityEntryId() {
        return activityEntryId;
    }

    public UUID getSessionTypeId() {
        return sessionTypeId;
    }

    void setSessionTypeId(UUID sessionTypeId) {
        this.sessionTypeId = sessionTypeId;
    }

    public String getNotes() {
        return notes;
    }

    void planFrom(UUID blockId, Integer weekNo, UUID sessionTemplateId) {
        this.blockId = blockId;
        this.weekNo = weekNo;
        this.sessionTemplateId = sessionTemplateId;
    }

    void setName(String name) {
        this.name = name;
    }

    void setTimes(Instant startedAt, Instant endedAt, LocalDate occurredOn) {
        this.startedAt = startedAt;
        this.endedAt = endedAt;
        this.occurredOn = occurredOn;
    }

    void setNotes(String notes) {
        this.notes = notes;
    }

    void setPrevious(UUID previousSessionId, BigDecimal previousVolume) {
        this.previousSessionId = previousSessionId;
        this.previousVolume = ValueChecks.scaled(previousVolume, 2);
    }

    void finish(Instant endedAt) {
        this.status = WorkoutStatus.FINISHED;
        if (this.endedAt == null) {
            this.endedAt = endedAt;
        }
    }

    void setVolume(BigDecimal volume) {
        this.volume = ValueChecks.scaled(volume, 2);
    }

    void setCalories(Integer activeKcal, KcalSource source, UUID activityEntryId) {
        this.activeKcal = activeKcal;
        this.kcalSource = source;
        this.activityEntryId = activityEntryId;
    }

    void setWatchKcal(Integer watchKcal) {
        this.watchKcal = watchKcal;
    }

    /** What the watch app measured for the session (FR-WATCH-08); each null when it measured none. */
    void setWorn(Integer wearKcal, Integer heartRateAvg, Integer heartRateMax) {
        this.wearKcal = wearKcal;
        this.heartRateAvg = heartRateAvg;
        this.heartRateMax = heartRateMax;
    }

    /**
     * @param made what it was made from
     * @param from the session it was scaled from; null when the coach made it
     */
    void setCoachKcal(int coachKcal, int coachTotalKcal, String basis, BurnFingerprint made, UUID from) {
        this.coachKcal = coachKcal;
        this.coachTotalKcal = coachTotalKcal;
        this.coachKcalBasis = basis;
        this.coachKcalSignature = made.signature();
        this.coachKcalContext = made.context();
        this.coachKcalBodyweight = ValueChecks.scaled(made.bodyweight(), 1);
        this.coachKcalVolume = ValueChecks.scaled(made.volume(), 2);
        this.coachKcalFrom = from;
        this.kcalStale = false;
    }

    /** The sets changed: the coach's estimate is asked for again (FR-TRN-14). */
    void markKcalStale() {
        if (coachKcal != null) {
            this.kcalStale = true;
        }
    }
}
