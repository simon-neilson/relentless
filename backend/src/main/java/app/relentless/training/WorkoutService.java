package app.relentless.training;

import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentService;
import app.relentless.sessions.SessionRegistry;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Logging a session (FR-TRN-07 to FR-TRN-15): starting it from the block's next session, logging
 * and editing sets, changing exercises mid-session, and finishing with a summary, records and
 * calories. Every write returns the whole overview, so the phone redraws from one response.
 *
 * <p>Ids are made on the phone, and logging a set with a known id replaces it, so a session logged
 * offline can be replayed safely when the phone is back online (FR-TRN-15).
 *
 * <p>Each call binds the person and checks consent here, then hands over to the part that answers
 * it: {@link WorkoutReads}, {@link WorkoutStarts}, {@link WorkoutSets}, {@link SessionExercises},
 * {@link WorkoutFinishes} and {@link WorkoutEdits}. Changes made outside Train go through {@link
 * WorkoutLogChanges}.
 */
@Service
public class WorkoutService {

    private final RowLevelSecurity rowLevelSecurity;
    private final ConsentService consents;
    private final WorkoutReads reads;
    private final WorkoutStarts starts;
    private final WorkoutSets sets;
    private final SessionExercises exercises;
    private final WorkoutFinishes finishes;
    private final WorkoutEdits edits;

    WorkoutService(
            RowLevelSecurity rowLevelSecurity,
            ConsentService consents,
            WorkoutReads reads,
            WorkoutStarts starts,
            WorkoutSets sets,
            SessionExercises exercises,
            WorkoutFinishes finishes,
            WorkoutEdits edits) {
        this.rowLevelSecurity = rowLevelSecurity;
        this.consents = consents;
        this.reads = reads;
        this.starts = starts;
        this.sets = sets;
        this.exercises = exercises;
        this.finishes = finishes;
        this.edits = edits;
    }

    /**
     * The session's category, which says how the coach reviews it (FR-TRN-41, FR-COACH-03); empty
     * if the session is gone.
     */
    @Transactional(readOnly = true)
    public Optional<SessionRegistry.Category> category(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        return reads.category(userId, sessionId);
    }

    /** Whether the user has this session. */
    @Transactional(readOnly = true)
    public boolean exists(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        return reads.exists(userId, sessionId);
    }

    /** Whether the session was started from a clinician's plan (FR-TRN-43). */
    @Transactional(readOnly = true)
    public boolean fromClinicianPlan(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        return reads.fromClinicianPlan(userId, sessionId);
    }

    /**
     * What was done of a clinician's plan since it was set or last reviewed (FR-TRN-43). It counts
     * sessions of the same plan in other blocks, such as a copy, which carries it over.
     */
    @Transactional(readOnly = true)
    public WorkoutApi.PlanRecord planRecord(UUID userId, UUID templateId) {
        rowLevelSecurity.bindUser(userId);
        return reads.planRecord(userId, templateId);
    }

    // --- The program cursor (FR-TRN-07, SPEC §5.6) ---

    @Transactional(readOnly = true)
    public WorkoutApi.NextSession next(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return reads.next(userId);
    }

    // --- Sessions ---

    @Transactional
    public WorkoutApi.WorkoutView start(UUID userId, WorkoutApi.StartWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return starts.start(userId, request);
    }

    @Transactional(readOnly = true)
    public WorkoutApi.WorkoutView get(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        return reads.get(userId, workoutId);
    }

    /** Sessions newest first, optionally between two dates. */
    @Transactional(readOnly = true)
    public WorkoutApi.WorkoutsResponse list(UUID userId, LocalDate from, LocalDate to) {
        rowLevelSecurity.bindUser(userId);
        return reads.list(userId, from, to);
    }

    @Transactional
    public WorkoutApi.WorkoutView update(UUID userId, UUID workoutId, WorkoutApi.UpdateWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return edits.update(userId, workoutId, request);
    }

    /** Discards a session and everything logged in it, with its activity entry. */
    @Transactional
    public void discard(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        edits.discard(userId, workoutId);
    }

    // --- Units (FR-TRN-49) ---

    /**
     * Relabels an exercise's sets as typed in {@code request.unit()}: the numbers stay. Each set's
     * counted load follows, and the sessions they're in, and every later one, are worked out again,
     * as after any change to a set (FR-TRN-48).
     */
    @Transactional
    public ExerciseApi.RelabelSetsResponse relabelSets(
            UUID userId, UUID exerciseId, ExerciseApi.RelabelSetsRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return sets.relabelSets(userId, exerciseId, request);
    }

    // --- Sets (FR-TRN-08, FR-TRN-12) ---

    @Transactional
    public WorkoutApi.WorkoutView logSet(UUID userId, UUID workoutId, WorkoutApi.LogSetRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return sets.logSet(userId, workoutId, request);
    }

    @Transactional
    public WorkoutApi.WorkoutView updateSet(UUID userId, UUID setId, WorkoutApi.UpdateSetRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return sets.updateSet(userId, setId, request);
    }

    @Transactional
    public WorkoutApi.WorkoutView deleteSet(UUID userId, UUID setId, @Nullable Long expectedVersion) {
        rowLevelSecurity.bindUser(userId);
        return sets.deleteSet(userId, setId, expectedVersion);
    }

    // --- Exercises within a session (FR-TRN-12) ---

    @Transactional
    public WorkoutApi.WorkoutView addExercise(
            UUID userId, UUID workoutId, WorkoutApi.AddWorkoutExerciseRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return exercises.addExercise(userId, workoutId, request);
    }

    @Transactional
    public WorkoutApi.WorkoutView updateExercise(
            UUID userId, UUID workoutId, UUID workoutExerciseId, WorkoutApi.UpdateWorkoutExerciseRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return exercises.updateExercise(userId, workoutId, workoutExerciseId, request);
    }

    @Transactional
    public WorkoutApi.WorkoutView removeExercise(UUID userId, UUID workoutId, UUID workoutExerciseId) {
        rowLevelSecurity.bindUser(userId);
        return exercises.removeExercise(userId, workoutId, workoutExerciseId);
    }

    // --- Finishing (FR-TRN-13, FR-TRN-14) ---

    @Transactional
    public WorkoutApi.WorkoutView finish(UUID userId, UUID workoutId, WorkoutApi.FinishWorkoutRequest request) {
        rowLevelSecurity.bindUser(userId);
        requireHealthDataConsent(userId);
        return finishes.finish(userId, workoutId, request);
    }

    @Transactional(readOnly = true)
    public WorkoutApi.SuggestionsResponse suggestions(UUID userId, UUID workoutId) {
        rowLevelSecurity.bindUser(userId);
        return reads.suggestions(userId, workoutId);
    }

    /** The session's overview, as every call here returns it. */
    WorkoutApi.WorkoutView view(UUID userId, WorkoutSession session) {
        return reads.view(userId, session);
    }

    private void requireHealthDataConsent(UUID userId) {
        if (!consents.isCurrent(userId, ConsentKind.HEALTH_DATA)) {
            throw problem(HttpStatus.FORBIDDEN, "Agree to storing your health information first.");
        }
    }
}
