package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Training")
class WorkoutController {

    private final WorkoutService workouts;
    private final WorkoutPreview previews;
    private final SessionBurns burns;
    private final SessionBurnsRunner runner;

    WorkoutController(WorkoutService workouts, WorkoutPreview previews, SessionBurns burns, SessionBurnsRunner runner) {
        this.workouts = workouts;
        this.previews = previews;
        this.burns = burns;
        this.runner = runner;
    }

    @GetMapping("/training/next")
    @Operation(
            operationId = "getNextSession",
            summary = "The next session in your block, with the volume to beat",
            description = "The template after the last one finished in the active block, wrapping into the next week.")
    WorkoutApi.NextSession next(CurrentUser user) {
        return workouts.next(user.id());
    }

    @GetMapping("/training/suggestions")
    @Operation(operationId = "getSuggestions", summary = "Suggested weights for the sets still to do in a session")
    WorkoutApi.SuggestionsResponse suggestions(CurrentUser user, @RequestParam UUID workoutId) {
        return workouts.suggestions(user.id(), workoutId);
    }

    @GetMapping("/training/preview")
    @Operation(
            operationId = "previewWorkout",
            summary = "A session as it would start now, without starting it",
            description = "Kept on the phone so the session can start with no connection (FR-TRN-15). The ids in it"
                    + " are placeholders: start the session with ids of your own.")
    WorkoutApi.WorkoutView preview(
            CurrentUser user, @RequestParam UUID sessionTemplateId, @RequestParam(required = false) Integer weekNo) {
        return previews.preview(user.id(), sessionTemplateId, weekNo);
    }

    @GetMapping("/workouts")
    @Operation(operationId = "listWorkouts", summary = "Your sessions: any under way, then finished ones, newest first")
    WorkoutApi.WorkoutsResponse list(
            CurrentUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return workouts.list(user.id(), from, to);
    }

    @PostMapping("/workouts")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "startWorkout",
            summary = "Start a session",
            description = "From a session template, or free with a name. Starting again with the same id returns it.")
    WorkoutApi.WorkoutView start(CurrentUser user, @Valid @RequestBody WorkoutApi.StartWorkoutRequest request) {
        return workouts.start(user.id(), request);
    }

    @GetMapping("/session-templates/{templateId}/record")
    @Operation(
            operationId = "getPlanRecord",
            summary = "What was done of a clinician's plan since it was set or last reviewed (FR-TRN-43)")
    WorkoutApi.PlanRecord planRecord(CurrentUser user, @PathVariable UUID templateId) {
        return workouts.planRecord(user.id(), templateId);
    }

    @GetMapping("/workouts/{id}")
    @Operation(operationId = "getWorkout", summary = "A session's overview: every exercise and set beside last time")
    WorkoutApi.WorkoutView get(CurrentUser user, @PathVariable UUID id) {
        return workouts.get(user.id(), id);
    }

    @PatchMapping("/workouts/{id}")
    @Operation(operationId = "updateWorkout", summary = "Rename, re-time, back-date or add notes to a session")
    WorkoutApi.WorkoutView update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody WorkoutApi.UpdateWorkoutRequest request) {
        return workouts.update(user.id(), id, request);
    }

    @DeleteMapping("/workouts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "discardWorkout", summary = "Discard a session and everything logged in it")
    void discard(CurrentUser user, @PathVariable UUID id) {
        workouts.discard(user.id(), id);
    }

    @PostMapping("/workouts/{id}/sets")
    @Operation(
            operationId = "logSet",
            summary = "Log a set",
            description =
                    "Logging again with the same id replaces the set, so it's safe to resend after being offline.")
    WorkoutApi.WorkoutView logSet(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody WorkoutApi.LogSetRequest request) {
        return workouts.logSet(user.id(), id, request);
    }

    @PatchMapping("/sets/{id}")
    @Operation(operationId = "updateSet", summary = "Change a logged set")
    WorkoutApi.WorkoutView updateSet(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody WorkoutApi.UpdateSetRequest request) {
        return workouts.updateSet(user.id(), id, request);
    }

    @DeleteMapping("/sets/{id}")
    @Operation(
            operationId = "deleteSet",
            summary = "Remove a logged set",
            description = "With expectedVersion, a set changed since that version is kept and the answer is 409"
                    + " CHANGED_ELSEWHERE (FR-SYNC-05).")
    WorkoutApi.WorkoutView deleteSet(
            CurrentUser user, @PathVariable UUID id, @RequestParam(required = false) @Nullable Long expectedVersion) {
        return workouts.deleteSet(user.id(), id, expectedVersion);
    }

    @PostMapping("/workouts/{id}/exercises")
    @Operation(operationId = "addWorkoutExercise", summary = "Add an exercise to this session only")
    WorkoutApi.WorkoutView addExercise(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody WorkoutApi.AddWorkoutExerciseRequest request) {
        return workouts.addExercise(user.id(), id, request);
    }

    @PatchMapping("/workouts/{id}/exercises/{exerciseEntryId}")
    @Operation(
            operationId = "updateWorkoutExercise",
            summary = "Swap an exercise, or change its sets, range, rest or place, for this session only")
    WorkoutApi.WorkoutView updateExercise(
            CurrentUser user,
            @PathVariable UUID id,
            @PathVariable UUID exerciseEntryId,
            @Valid @RequestBody WorkoutApi.UpdateWorkoutExerciseRequest request) {
        return workouts.updateExercise(user.id(), id, exerciseEntryId, request);
    }

    @DeleteMapping("/workouts/{id}/exercises/{exerciseEntryId}")
    @Operation(operationId = "removeWorkoutExercise", summary = "Remove an exercise and its sets from this session")
    WorkoutApi.WorkoutView removeExercise(CurrentUser user, @PathVariable UUID id, @PathVariable UUID exerciseEntryId) {
        return workouts.removeExercise(user.id(), id, exerciseEntryId);
    }

    @PostMapping("/workouts/{id}/finish")
    @Operation(
            operationId = "finishWorkout",
            summary = "Finish a session",
            description = "Works out the summary and records, and records the session's calories as an activity entry.")
    WorkoutApi.WorkoutView finish(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) WorkoutApi.FinishWorkoutRequest request) {
        return workouts.finish(user.id(), id, request);
    }

    @PostMapping("/workouts/burns")
    @Operation(
            operationId = "estimateSessionBurns",
            summary = "Have the coach estimate the burn of finished sessions",
            description = "For finished sessions without the coach's estimate yet, or whose sets changed since, newest"
                    + " first and a few at a time: the coach estimates the active kcal from the sets, reps, loads and"
                    + " set times, the bodyweight and the context sections. The larger of that and the watch's figure"
                    + " becomes the session's activity entry. Calls Claude, so it can take a while; ask again while"
                    + " some remain.")
    WorkoutApi.SessionBurnsResponse estimateBurns(CurrentUser user) {
        return burns.estimatePending(user.id());
    }

    @PostMapping("/workouts/burns/start")
    @Operation(
            operationId = "startSessionBurns",
            summary = "Have the coach work through the burns still to estimate, on the server",
            description = "Starts estimating, a batch at a time, the burns of finished sessions that wait for the"
                    + " coach, and carries on without the app. Returns at once with how many remain; read progress"
                    + " with getSessionBurnsStatus.")
    WorkoutApi.SessionBurnsStatus startBurns(CurrentUser user) {
        return runner.start(user.id());
    }

    @GetMapping("/workouts/burns/status")
    @Operation(
            operationId = "getSessionBurnsStatus",
            summary = "How many sessions still wait for the coach's burn estimate")
    WorkoutApi.SessionBurnsStatus burnsStatus(CurrentUser user) {
        return runner.status(user.id());
    }
}
