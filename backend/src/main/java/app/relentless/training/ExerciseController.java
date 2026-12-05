package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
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
class ExerciseController {

    private final ExerciseService exercises;
    private final WorkoutService workouts;

    ExerciseController(ExerciseService exercises, WorkoutService workouts) {
        this.exercises = exercises;
        this.workouts = workouts;
    }

    @GetMapping("/muscles")
    @Operation(operationId = "listMuscles", summary = "Muscle groups and their muscles")
    ExerciseApi.MuscleGroupsResponse muscles(CurrentUser user) {
        return exercises.muscles(user.id());
    }

    @PostMapping("/muscles")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "addMuscle", summary = "Add a muscle of your own to a group")
    ExerciseApi.MuscleGroupsResponse addMuscle(
            CurrentUser user, @Valid @RequestBody ExerciseApi.AddMuscleRequest request) {
        return exercises.addMuscle(user.id(), request);
    }

    @GetMapping("/exercises")
    @Operation(
            operationId = "listExercises",
            summary = "Your exercise library",
            description = "Filtered by name or alias (q), a muscle or group key (muscle) and equipment.")
    ExerciseApi.ExercisesResponse list(
            CurrentUser user,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String muscle,
            @RequestParam(required = false) Equipment equipment,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @Parameter(description = "Only exercises with a counted set in a finished session, for reports")
                    @RequestParam(defaultValue = "false")
                    boolean logged) {
        return exercises.list(user.id(), q, muscle, equipment, includeArchived, logged);
    }

    @GetMapping("/exercises/duplicates")
    @Operation(
            operationId = "listExerciseDuplicates",
            summary = "Exercises that are likely the same one",
            description = "Groups whose names or aliases have the same words in another order, to offer a merge.")
    ExerciseApi.ExerciseDuplicatesResponse duplicates(CurrentUser user) {
        return exercises.duplicates(user.id());
    }

    @PostMapping("/exercises")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createExercise", summary = "Add an exercise to your library")
    ExerciseApi.ExerciseItem create(CurrentUser user, @Valid @RequestBody ExerciseApi.CreateExerciseRequest request) {
        return exercises.create(user.id(), request);
    }

    @PostMapping("/exercises/import")
    @Operation(
            operationId = "importExercises",
            summary = "Add the exercises named in your gym log",
            description = "Names already in your library are matched. New ones carry the coach's proposal for"
                    + " equipment, muscles, weight rule and step, to review.")
    ExerciseApi.ImportExercisesResponse importExercises(
            CurrentUser user, @Valid @RequestBody ExerciseApi.ImportExercisesRequest request) {
        return exercises.importFromGrid(user.id(), request);
    }

    @GetMapping("/exercises/catalog")
    @Operation(
            operationId = "listCatalogExercises",
            summary = "Starter exercises you haven't added yet",
            description = "Gym-standard exercises with their muscles, equipment and weight rule. Ones already in"
                    + " your library, by name or alias, are left out.")
    ExerciseApi.CatalogExercisesResponse catalog(CurrentUser user) {
        return exercises.catalog(user.id());
    }

    @PostMapping("/exercises/catalog/{key}")
    @Operation(
            operationId = "addCatalogExercise",
            summary = "Add a starter exercise to your library",
            description = "Returns the exercise in your library. If you already have it, nothing is added.")
    ExerciseApi.ExerciseItem addFromCatalog(CurrentUser user, @PathVariable String key) {
        return exercises.addFromCatalog(user.id(), key);
    }

    @GetMapping("/exercises/{id}")
    @Operation(operationId = "getExercise", summary = "One exercise")
    ExerciseApi.ExerciseItem get(CurrentUser user, @PathVariable UUID id) {
        return exercises.get(user.id(), id);
    }

    @PatchMapping("/exercises/{id}")
    @Operation(
            operationId = "updateExercise",
            summary = "Change an exercise",
            description = "Changing the weight rule asks whether to recount past sets: recalculatePastSets.")
    ExerciseApi.ExerciseItem update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ExerciseApi.UpdateExerciseRequest request) {
        return exercises.update(user.id(), id, request);
    }

    @DeleteMapping("/exercises/{id}")
    @Operation(
            operationId = "removeExercise",
            summary = "Delete an exercise",
            description = "An exercise with history is archived instead, so past sessions and reports stay intact.")
    ExerciseApi.RemoveExerciseResponse remove(CurrentUser user, @PathVariable UUID id) {
        return exercises.remove(user.id(), id);
    }

    @PostMapping("/exercises/{id}/restore")
    @Operation(operationId = "restoreExercise", summary = "Bring an archived exercise back")
    ExerciseApi.ExerciseItem restore(CurrentUser user, @PathVariable UUID id) {
        return exercises.restore(user.id(), id);
    }

    @PostMapping("/exercises/{id}/merge")
    @Operation(
            operationId = "mergeExercise",
            summary = "Merge a duplicate into another exercise",
            description =
                    "Its history moves to the exercise kept, its name becomes an alias there, and it is archived.")
    ExerciseApi.ExerciseMergeResult merge(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ExerciseApi.MergeExerciseRequest request) {
        return exercises.merge(user.id(), id, request.intoId());
    }

    @PostMapping("/exercises/merges/{mergeId}/undo")
    @Operation(
            operationId = "undoExerciseMerge",
            summary = "Undo a merge",
            description = "What the merge moved goes back, the names it added come off, and the duplicate is restored.")
    ExerciseApi.ExerciseItem undoMerge(CurrentUser user, @PathVariable UUID mergeId) {
        return exercises.undoMerge(user.id(), mergeId);
    }

    @PostMapping("/exercises/{id}/relabel-sets")
    @Operation(
            operationId = "relabelExerciseSets",
            summary = "Say an exercise's sets were typed in kg or lb",
            description = "The numbers stay and the unit changes (66 kg becomes 66 lb), for sets typed in the wrong"
                    + " unit (FR-TRN-49). Records, comparisons, volumes and burns are worked out again. To undo,"
                    + " send the ids it returns with the unit they were in.")
    ExerciseApi.RelabelSetsResponse relabelSets(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody ExerciseApi.RelabelSetsRequest request) {
        return workouts.relabelSets(user.id(), id, request);
    }

    @PostMapping("/exercises/duplicates/dismiss")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "dismissExerciseDuplicates",
            summary = "Mark likely duplicates as not the same",
            description = "The group isn't offered as likely duplicates again.")
    void dismissDuplicates(CurrentUser user, @Valid @RequestBody ExerciseApi.DismissDuplicatesRequest request) {
        exercises.dismissDuplicates(user.id(), request.exerciseIds());
    }
}
