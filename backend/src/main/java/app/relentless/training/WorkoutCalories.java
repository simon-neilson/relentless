package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.library.LibraryService;
import app.relentless.sessions.SessionRegistry;
import app.relentless.settings.SettingsService;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A finished session's burn (FR-TRN-14): the larger of what a device measured and the coach's
 * estimate from its sets, or a stand-in from its length, kept as the session's activity entry for
 * the day. Split from {@link WorkoutService} (code review of 5 Dec 2026), which logs the sets.
 */
@Service
public class WorkoutCalories {

    private final WorkoutSessionRepository sessions;
    private final SetEntryRepository sets;
    private final TrainingHistory history;
    private final WatchSessions watch;
    private final TrainingActivities activities;
    private final LibraryService library;
    private final SettingsService settings;
    private final RowLevelSecurity rowLevelSecurity;
    private final SessionEnergy energy;

    WorkoutCalories(
            WorkoutSessionRepository sessions,
            SetEntryRepository sets,
            TrainingHistory history,
            WatchSessions watch,
            TrainingActivities activities,
            LibraryService library,
            SettingsService settings,
            RowLevelSecurity rowLevelSecurity,
            SessionEnergy energy) {
        this.sessions = sessions;
        this.sets = sets;
        this.history = history;
        this.watch = watch;
        this.activities = activities;
        this.library = library;
        this.settings = settings;
        this.rowLevelSecurity = rowLevelSecurity;
        this.energy = energy;
    }

    /** The session's active kcal as its activity entry, with any watch session that covers it. */
    void record(UUID userId, WorkoutSession session) {
        record(userId, session, true);
    }

    /**
     * The session's active kcal (FR-TRN-14), as its activity entry for the day: the larger of the
     * largest burn a device measured for it and the coach's estimate from the sets. With neither
     * yet, a stand-in from its length until the coach's estimate arrives ({@link SessionBurns}).
     *
     * @param fromWatch false to leave the watch session out, when it was taken off
     */
    private void record(UUID userId, WorkoutSession session, boolean fromWatch) {
        Optional<Integer> watched = fromWatch
                ? watch.claim(userId, session.getId(), session.getStartedAt(), session.getEndedAt())
                : Optional.empty();
        session.setWatchKcal(largerDevice(watched.orElse(null), session.getWearKcal()));
        applyCalories(userId, session);
    }

    /**
     * The larger of two devices' measures of one session, never their sum: the watch app's own is
     * one more device, compared with the others (FR-WATCH-08, FR-TRN-14). Null when neither measured.
     */
    static Integer largerDevice(Integer measured, Integer worn) {
        if (measured == null) {
            return worn;
        }
        return worn == null ? measured : Math.max(measured, worn);
    }

    /**
     * Counts the larger of the session's watch and coach figures, or else a stand-in from its length.
     * A session whose type burns no energy counts nothing: its entry has its minutes only (FR-TRN-41).
     */
    // INTEGRATION(M12): turning a type's or category's burn on applies its sessions' calories again (slice 5).
    private void applyCalories(UUID userId, WorkoutSession session) {
        long minutes =
                Duration.between(session.getStartedAt(), session.getEndedAt()).toMinutes();
        if (!energy.burns(userId, session)) {
            saveCalories(userId, session, minutes, null, null, null);
            return;
        }
        Integer fromWatch = session.getWatchKcal();
        Integer fromCoach = session.getCoachKcal();
        if (fromWatch != null || fromCoach != null) {
            boolean watchWins = fromCoach == null || (fromWatch != null && fromWatch >= fromCoach);
            if (watchWins) {
                saveCalories(userId, session, minutes, fromWatch, KcalSource.WATCH, null);
            } else {
                saveCalories(userId, session, minutes, fromCoach, KcalSource.COACH, session.getCoachKcalBasis());
            }
            if (fromWatch != null) {
                // The watch's burn teaches a matching library activity its typical burn (FR-ACT-04).
                library.observeMatching(
                        userId,
                        session.getName(),
                        typeKey(userId, session),
                        BigDecimal.valueOf(fromWatch),
                        BigDecimal.valueOf(minutes),
                        true);
            }
            return;
        }
        BigDecimal learned = learnedRate(userId, session);
        KcalSource source = learned == null ? KcalSource.DEFAULT : KcalSource.LEARNED;
        BigDecimal rate = learned != null
                ? learned
                : settings.value(userId, "training.defaultKcalPerMin").decimalValue();
        saveCalories(userId, session, minutes, SessionCalories.estimate(minutes, rate), source, null);
    }

    /**
     * The kcal-per-minute rate the watch has shown for sessions of this name, or null with too few
     * (SPEC §5.6). Read inside a transaction bound to the user.
     */
    BigDecimal learnedRate(UUID userId, WorkoutSession session) {
        List<SessionCalories.Recorded> recorded =
                history.finishedBefore(userId, session.getStartedAt(), session.getId()).stream()
                        .filter(s -> s.getWatchKcal() != null && s.getEndedAt() != null)
                        .filter(s ->
                                ExerciseService.normal(s.getName()).equals(ExerciseService.normal(session.getName())))
                        .map(s -> new SessionCalories.Recorded(
                                Duration.between(s.getStartedAt(), s.getEndedAt())
                                        .toMinutes(),
                                s.getWatchKcal()))
                        .toList();
        return SessionCalories.learnedRate(recorded);
    }

    private void saveCalories(
            UUID userId, WorkoutSession session, long minutes, Integer kcal, KcalSource source, String basis) {
        UUID entry = activities
                .record(
                        userId,
                        new TrainingActivities.SessionActivity(
                                session.getId(),
                                typeKey(userId, session),
                                session.getOccurredOn(),
                                session.getStartedAt(),
                                (int) minutes,
                                session.getWeekNo() == null
                                        ? session.getName()
                                        : session.getName() + " · Week " + session.getWeekNo(),
                                kcal,
                                source,
                                basis,
                                distanceKm(session)))
                .orElse(null);
        session.setCalories(kcal, source, entry);
        sessions.saveAndFlush(session);
    }

    /**
     * A watch session synced after the workout finished, with the largest full burn any device
     * measured for it: the larger of that and the coach's counts.
     */
    void attachWatch(UUID userId, UUID workoutId, Double kcal) {
        WorkoutSession session = sessions.findByIdAndUserId(workoutId, userId).orElseThrow(() -> notFound("session"));
        if (!session.isFinished() || kcal == null) {
            return;
        }
        session.setWatchKcal(largerDevice((int) Math.round(kcal), session.getWearKcal()));
        applyCalories(userId, session);
    }

    /** The watch session was deleted or its data removed: back to the coach's figure, or a stand-in. */
    void detachWatch(UUID userId, UUID workoutId) {
        sessions.findByIdAndUserId(workoutId, userId)
                .filter(WorkoutSession::isFinished)
                .ifPresent(session -> record(userId, session, false));
    }

    /**
     * The coach's estimate for a finished session arrived ({@link SessionBurns}): the larger of it
     * and the watch's counts. Ignored if the session has gone or isn't finished any more.
     */
    @Transactional
    public void saveCoachBurn(
            UUID userId, UUID workoutId, int kcal, int totalKcal, String basis, BurnFingerprint made, UUID scaledFrom) {
        rowLevelSecurity.bindUser(userId);
        sessions.findByIdAndUserId(workoutId, userId)
                .filter(WorkoutSession::isFinished)
                .ifPresent(session -> {
                    session.setCoachKcal(kcal, totalKcal, basis, made, scaledFrom);
                    applyCalories(userId, session);
                });
    }

    /**
     * The activity word the session's entry carries: its type's key (FR-TRN-39). A word nothing
     * means only when the person has no types at all, and then it's no session's word.
     */
    private String typeKey(UUID userId, WorkoutSession session) {
        return energy.type(userId, session).map(SessionRegistry.Type::key).orElse("session");
    }

    /** The distance the session's sets recorded, in km, or null if none did (FR-TRN-40). */
    private BigDecimal distanceKm(WorkoutSession session) {
        BigDecimal meters = SessionHeadlines.Totals.of(sets.findBySessionIdOrderBySetNoAsc(session.getId()))
                .meters();
        return meters.signum() == 0
                ? null
                : meters.divide(BigDecimal.valueOf(1000), 3, java.math.RoundingMode.HALF_EVEN);
    }
}
