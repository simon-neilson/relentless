package app.relentless.training;

import static app.relentless.training.TrainingProblems.notFound;
import static app.relentless.training.TrainingProblems.problem;

import app.relentless.common.web.Problems;
import app.relentless.user.WeightUnit;
import java.time.Clock;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Logging, changing and deleting sets (FR-TRN-08, FR-TRN-12), and relabelling an exercise's sets
 * in another unit (FR-TRN-49). A finished session's figures follow each change (FR-TRN-48). Part
 * of {@link WorkoutService}.
 */
@Component
class WorkoutSets {

    private final WorkoutSessionRepository sessions;
    private final SetEntryRepository sets;
    private final WorkoutExerciseRepository workoutExercises;
    private final ExerciseService exercises;
    private final SetQuantities quantities;
    private final WorkoutRefreshes refreshes;
    private final WorkoutReads reads;
    private final Clock clock;

    WorkoutSets(
            WorkoutSessionRepository sessions,
            SetEntryRepository sets,
            WorkoutExerciseRepository workoutExercises,
            ExerciseService exercises,
            SetQuantities quantities,
            WorkoutRefreshes refreshes,
            WorkoutReads reads,
            Clock clock) {
        this.sessions = sessions;
        this.sets = sets;
        this.workoutExercises = workoutExercises;
        this.exercises = exercises;
        this.quantities = quantities;
        this.refreshes = refreshes;
        this.reads = reads;
        this.clock = clock;
    }

    // --- Units (FR-TRN-49) ---

    /**
     * Relabels an exercise's sets as typed in {@code request.unit()}: the numbers stay. Each set's
     * counted load follows, and the sessions they're in, and every later one, are worked out again,
     * as after any change to a set (FR-TRN-48).
     */
    ExerciseApi.RelabelSetsResponse relabelSets(UUID userId, UUID exerciseId, ExerciseApi.RelabelSetsRequest request) {
        Exercise exercise = exercises.load(userId, exerciseId);
        WeightUnit to = request.unit();
        WeightUnit from = to == WeightUnit.KG ? WeightUnit.LB : WeightUnit.KG;
        Set<UUID> only = request.setIds() == null ? null : Set.copyOf(request.setIds());
        List<SetEntry> relabelled = sets.findByUserIdAndExerciseId(userId, exerciseId).stream()
                .filter(s -> s.loadEnteredOrNull() != null && s.getEnteredUnit() == from)
                .filter(s -> only == null || only.contains(s.getId()))
                .toList();
        for (SetEntry set : relabelled) {
            set.relabel(to);
            set.recount(set.getWeightRule(), SetQuantities.recounted(exercise, set));
        }
        sets.saveAllAndFlush(relabelled);
        Set<UUID> touched = relabelled.stream().map(SetEntry::getSessionId).collect(Collectors.toSet());
        List<WorkoutSession> edited = sessions.findByUserIdAndIdIn(userId, touched).stream()
                .filter(WorkoutSession::isFinished)
                .toList();
        // Their burns read the volume, so the coach's estimates are asked for again (FR-TRN-14).
        edited.forEach(WorkoutSession::markKcalStale);
        sessions.saveAllAndFlush(edited);
        edited.stream()
                .map(WorkoutSession::getStartedAt)
                .min(Comparator.naturalOrder())
                .ifPresent(earliest -> refreshes.refreshFrom(userId, earliest));
        return new ExerciseApi.RelabelSetsResponse(
                relabelled.stream().map(SetEntry::getId).toList(), to, from);
    }

    // --- Sets (FR-TRN-08, FR-TRN-12) ---

    WorkoutApi.WorkoutView logSet(UUID userId, UUID workoutId, WorkoutApi.LogSetRequest request) {
        WorkoutSession session = reads.load(userId, workoutId);
        WorkoutExercise we =
                SessionExercises.workoutExercise(workoutExercises, userId, session, request.workoutExerciseId());
        SetEntry set = loggedOver(userId, session, request);
        List<SetEntry> here = sets.findBySessionIdOrderBySetNoAsc(session.getId());
        final SetEntry current = set;
        boolean taken = here.stream()
                .anyMatch(s -> s.getWorkoutExerciseId().equals(we.getId())
                        && s.getSetNo() == request.setNo()
                        && (current == null || !Objects.equals(s.getId(), current.getId())));
        if (taken) {
            throw problem(HttpStatus.CONFLICT, "That set is already logged; change it instead.");
        }
        boolean isNew = set == null;
        if (isNew) {
            WorkoutApi.SuggestionView suggestion = suggestionFor(userId, session, we.getId(), request.setNo());
            set = new SetEntry(request.id() == null ? UUID.randomUUID() : request.id(), userId, session.getId());
            set.suggested(suggestion == null ? null : suggestion.load(), suggestion == null ? null : suggestion.reps());
        }
        Exercise exercise = exercises.load(userId, we.getExerciseId());
        set.placeIn(we, request.setNo());
        quantities.record(
                userId,
                session,
                exercise,
                set,
                new SetQuantities.Quantities(
                        request.loadEntered(),
                        request.unit() == null ? WeightUnit.KG : request.unit(),
                        request.reps(),
                        request.durationSeconds(),
                        request.distanceMeters(),
                        request.count(),
                        request.value()),
                request.bodyweightKg(),
                isNew ? null : set.getBodyweightUsed(),
                request.kind() == null ? SetKind.WORKING : request.kind(),
                request.rpe(),
                request.completedAt() == null ? clock.instant() : request.completedAt(),
                request.restSecondsActual(),
                request.notes() == null ? "" : request.notes().strip());
        set.restOff(Boolean.TRUE.equals(request.restOff()));
        // The watch app's heart rate stays when the set is logged again without it (FR-WATCH-08).
        if (request.heartRateAvg() != null || request.heartRateMax() != null) {
            set.heartRate(request.heartRateAvg(), request.heartRateMax());
        }
        if (request.setNo() > we.getPlannedSets()) {
            we.setPlannedSets(Math.min(12, request.setNo()));
            workoutExercises.save(we);
        }
        sets.saveAndFlush(set);
        if (session.isFinished()) {
            refreshes.refreshEdited(userId, session);
        }
        return reads.view(userId, session);
    }

    /**
     * The set a log with the same id logs over, if there is one: in this session, and at the version
     * the change was made from, if it names one (FR-SYNC-05).
     */
    private @Nullable SetEntry loggedOver(UUID userId, WorkoutSession session, WorkoutApi.LogSetRequest request) {
        SetEntry set = request.id() == null
                ? null
                : sets.findByIdAndUserId(request.id(), userId).orElse(null);
        if (set == null) {
            return null;
        }
        if (!set.getSessionId().equals(session.getId())) {
            throw problem(HttpStatus.CONFLICT, "That set belongs to another session.");
        }
        Problems.requireVersion(set.getVersion(), request.expectedVersion());
        return set;
    }

    WorkoutApi.WorkoutView updateSet(UUID userId, UUID setId, WorkoutApi.UpdateSetRequest request) {
        SetEntry set = sets.findByIdAndUserId(setId, userId).orElseThrow(() -> notFound("set"));
        Problems.requireVersion(set.getVersion(), request.expectedVersion());
        WorkoutSession session = reads.load(userId, set.getSessionId());
        Exercise exercise = exercises.load(userId, set.getExerciseId());
        quantities.record(
                userId,
                session,
                exercise,
                set,
                new SetQuantities.Quantities(
                        // A unit alone relabels: the number stays (FR-TRN-49).
                        request.loadEntered() == null ? set.enteredAmountOrNull() : request.loadEntered(),
                        request.unit() == null ? set.getEnteredUnit() : request.unit(),
                        request.reps() == null ? set.repsOrNull() : request.reps(),
                        request.durationSeconds() == null ? set.getDurationSeconds() : request.durationSeconds(),
                        request.distanceMeters() == null ? set.getDistanceMeters() : request.distanceMeters(),
                        request.count() == null ? set.getCount() : request.count(),
                        request.value() == null ? set.getValue() : request.value()),
                request.bodyweightKg(),
                set.getBodyweightUsed(),
                request.kind() == null ? set.getKind() : request.kind(),
                Boolean.TRUE.equals(request.clearRpe()) ? null : request.rpe() == null ? set.getRpe() : request.rpe(),
                set.getCompletedAt(),
                request.restSecondsActual() == null ? set.getRestSecondsActual() : request.restSecondsActual(),
                request.notes() == null ? set.getNotes() : request.notes().strip());
        sets.saveAndFlush(set);
        if (session.isFinished()) {
            refreshes.refreshEdited(userId, session);
        }
        return reads.view(userId, session);
    }

    WorkoutApi.WorkoutView deleteSet(UUID userId, UUID setId, @Nullable Long expectedVersion) {
        SetEntry set = sets.findByIdAndUserId(setId, userId).orElseThrow(() -> notFound("set"));
        Problems.requireVersion(set.getVersion(), expectedVersion);
        WorkoutSession session = reads.load(userId, set.getSessionId());
        sets.delete(set);
        sets.flush();
        if (session.isFinished()) {
            refreshes.refreshEdited(userId, session);
        }
        return reads.view(userId, session);
    }

    private WorkoutApi.SuggestionView suggestionFor(UUID userId, WorkoutSession session, UUID weId, int setNo) {
        return reads.view(userId, session).exercises().stream()
                .filter(e -> e.id().equals(weId))
                .flatMap(e -> e.sets().stream())
                .filter(s -> s.setNo() == setNo)
                .map(WorkoutApi.SetView::suggestion)
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);
    }
}
