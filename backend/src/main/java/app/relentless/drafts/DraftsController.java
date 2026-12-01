package app.relentless.drafts;

import app.relentless.common.web.CurrentUser;
import app.relentless.progress.ProgressTracker;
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
@RequestMapping("/api/v1/drafts")
@Tag(name = "Drafts", description = "Proposed entries from back-fills, imports and photos, reviewed day by day")
class DraftsController {

    private final DraftService drafts;
    private final ProgressTracker tracker;

    DraftsController(DraftService drafts, ProgressTracker tracker) {
        this.drafts = drafts;
        this.tracker = tracker;
    }

    @GetMapping
    @Operation(operationId = "getDrafts", summary = "Drafts waiting for review")
    DraftsApi.DraftsResponse list(CurrentUser user) {
        return drafts.list(user.id());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getDraft", summary = "A draft, day by day")
    DraftsApi.DraftView get(CurrentUser user, @PathVariable UUID id) {
        return drafts.get(user.id(), id);
    }

    @PatchMapping("/{id}")
    @Operation(
            operationId = "updateDraft",
            summary = "Edit a draft",
            description = "Add, change, remove, leave out or bring back items, and accept or reject its proposals.")
    DraftsApi.DraftView update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody DraftsApi.UpdateDraftRequest request) {
        return drafts.update(user.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "discardDraft", summary = "Throw a draft away")
    void discard(CurrentUser user, @PathVariable UUID id) {
        drafts.discard(user.id(), id);
    }

    @PostMapping("/{id}/commit")
    @Operation(
            operationId = "commitDraft",
            summary = "Save a draft's days",
            description = "Saves the included items on the days given (all when left out) as one change, which can be"
                    + " undone as a batch. Pass ?progress= with a token of your own to follow a long save at"
                    + " GET /progress/{token}.")
    DraftService.CommitResult commit(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) DraftsApi.CommitRequest request,
            @Parameter(description = "A token of your own, to follow the save at GET /progress/{token}")
                    @RequestParam(name = "progress", required = false)
                    UUID progress) {
        try (var followed = tracker.follow(user.id(), progress, DraftService.COMMIT_STEPS)) {
            return drafts.commit(user.id(), id, request == null ? null : request.dates(), followed);
        }
    }
}
