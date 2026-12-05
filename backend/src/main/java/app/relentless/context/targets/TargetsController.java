package app.relentless.context.targets;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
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
@RequestMapping("/api/v1/context")
@Tag(name = "Targets", description = "Measurable targets your context implies (FR-CTX-06)")
class TargetsController {

    private final TargetService targets;

    TargetsController(TargetService targets) {
        this.targets = targets;
    }

    @GetMapping("/targets")
    @Operation(
            operationId = "getTargets",
            summary = "Your derived targets",
            description = "Every target, or only those of one section or with one status. Only confirmed targets are"
                    + " used by the coach and the engine.")
    TargetsApi.TargetsResponse list(
            CurrentUser user,
            @RequestParam(required = false) UUID sectionId,
            @RequestParam(required = false) TargetStatus status) {
        return targets.list(user.id(), sectionId, status);
    }

    @GetMapping("/targets/{id}")
    @Operation(operationId = "getTarget", summary = "One derived target")
    TargetsApi.Target get(CurrentUser user, @PathVariable UUID id) {
        return targets.get(user.id(), id);
    }

    @PostMapping("/sections/{sectionId}/targets")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createTarget",
            summary = "Add a target of your own to a section",
            description = "It starts confirmed.")
    TargetsApi.Target create(
            CurrentUser user,
            @PathVariable UUID sectionId,
            @Valid @RequestBody TargetsApi.CreateTargetRequest request) {
        return targets.create(user.id(), sectionId, request);
    }

    @PostMapping("/sections/{sectionId}/targets/propose")
    @Operation(
            operationId = "proposeTargets",
            summary = "Ask the coach which targets a section implies",
            description = "New proposals are added for you to confirm, edit or reject. Targets the section already"
                    + " has, in any status, aren't proposed again. Takes a few seconds.")
    TargetsApi.TargetsResponse propose(CurrentUser user, @PathVariable UUID sectionId) {
        return targets.propose(user.id(), sectionId);
    }

    @PostMapping("/sections/{sectionId}/targets/after-save")
    @Operation(
            operationId = "checkGoalsAfterSave",
            summary = "After saving a section's text, look for changes to the goals it holds",
            description = "Only for a section in use that holds goals; any other answers checked false at once."
                    + " New goals, and changes to goals you have, wait on To check (D78). Takes a few seconds.")
    TargetsApi.GoalChangesResponse afterSave(CurrentUser user, @PathVariable UUID sectionId) {
        return targets.proposeAfterSave(user.id(), sectionId);
    }

    @PatchMapping("/targets/{id}")
    @Operation(
            operationId = "updateTarget",
            summary = "Edit a target, or confirm, reject or retire it",
            description = "Only the fields you send change, and the change becomes a new version. Answers 409 if the"
                    + " target is no longer at expectedVersion.")
    TargetsApi.Target update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody TargetsApi.UpdateTargetRequest request) {
        return targets.edit(user.id(), id, request);
    }

    @DeleteMapping("/targets/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteTarget", summary = "Delete a target and its history")
    void delete(CurrentUser user, @PathVariable UUID id) {
        targets.delete(user.id(), id);
    }

    @GetMapping("/targets/{id}/versions")
    @Operation(operationId = "getTargetVersions", summary = "A target's history, newest first")
    TargetsApi.TargetVersionsResponse versions(CurrentUser user, @PathVariable UUID id) {
        return targets.versions(user.id(), id);
    }
}
