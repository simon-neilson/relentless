package app.relentless.history;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "History", description = "Every change, with undo and revert (FR-HIST-01 to FR-HIST-03)")
class HistoryController {

    private final ChangesetService changesets;

    HistoryController(ChangesetService changesets) {
        this.changesets = changesets;
    }

    @GetMapping("/history")
    @Operation(
            operationId = "getHistory",
            summary = "Changes, newest first",
            description = "With from (and optionally to), the changes that touched entries dated in that range."
                    + " Without, the latest 100. With changes=false, each comes with its changeCount but"
                    + " not its changes, which GET /changesets/{id} has: far less to read for a long list.")
    HistoryApi.HistoryResponse history(
            CurrentUser user,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false, defaultValue = "true") boolean changes) {
        return changesets.history(user.id(), from, to, changes);
    }

    @GetMapping("/changesets/{id}")
    @Operation(operationId = "getChangeset", summary = "One change and what it touched")
    HistoryApi.ChangesetView get(CurrentUser user, @PathVariable UUID id) {
        return changesets.get(user.id(), id);
    }

    @PostMapping("/changesets/{id}/undo")
    @Operation(
            operationId = "undoChangeset",
            summary = "Undo a change",
            description = "Puts everything it touched back as it was. If later changes touched the same entries,"
                    + " answers 409 with the conflicts unless conflictMode says what to do.")
    HistoryApi.ApplyResult undo(
            CurrentUser user, @PathVariable UUID id, @RequestBody(required = false) HistoryApi.UndoRequest request) {
        return changesets.undo(user.id(), id, mode(request));
    }

    @PostMapping("/changesets/last/undo")
    @Operation(operationId = "undoLastChangeset", summary = "Undo your most recent change")
    HistoryApi.ApplyResult undoLast(CurrentUser user, @RequestBody(required = false) HistoryApi.UndoRequest request) {
        return changesets.undoLast(user.id(), mode(request));
    }

    @PostMapping("/revert")
    @Operation(
            operationId = "revert",
            summary = "Put a day, range or import back as it was",
            description = "With dryRun, only shows what would change (FR-HIST-03).")
    HistoryApi.ApplyResult revert(CurrentUser user, @Valid @RequestBody HistoryApi.RevertRequest request) {
        return changesets.revert(user.id(), request);
    }

    private static ConflictMode mode(HistoryApi.UndoRequest request) {
        return request == null
                ? ConflictMode.ASK
                : Objects.requireNonNullElse(request.conflictMode(), ConflictMode.ASK);
    }
}
