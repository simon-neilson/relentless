package app.relentless.training;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/block-interviews")
@Tag(name = "Training")
class BlockInterviewController {

    private final BlockInterviewService interviews;

    BlockInterviewController(BlockInterviewService interviews) {
        this.interviews = interviews;
    }

    @PostMapping
    @Operation(
            operationId = "startBlockInterview",
            summary = "Start building a block with the coach",
            description = "Gathers what the app knows, then the coach states what it will go with and the few questions"
                    + " still open, each with an answer picked (FR-TRN-33). Takes a few seconds. An interview still"
                    + " open is set aside.")
    BlockInterviewApi.BlockInterviewView start(
            CurrentUser user,
            @Valid @RequestBody(required = false) BlockInterviewApi.StartBlockInterviewRequest request) {
        return interviews.start(user.id(), request == null ? null : request.fromBlockId());
    }

    @GetMapping("/current")
    @Operation(operationId = "getCurrentBlockInterview", summary = "The block interview still open, to carry on with")
    BlockInterviewApi.CurrentBlockInterviewResponse current(CurrentUser user) {
        return interviews.current(user.id());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getBlockInterview", summary = "A block interview and where it's got to")
    BlockInterviewApi.BlockInterviewView get(CurrentUser user, @PathVariable UUID id) {
        return interviews.get(user.id(), id);
    }

    @PostMapping("/{id}/answer")
    @Operation(
            operationId = "answerBlockInterview",
            summary = "Change one of the coach's choices, or answer a question")
    BlockInterviewApi.BlockInterviewView answer(
            CurrentUser user,
            @PathVariable UUID id,
            @Valid @RequestBody BlockInterviewApi.BlockInterviewAnswerRequest request) {
        return interviews.answer(user.id(), id, request);
    }

    @PostMapping("/{id}/draft")
    @Operation(
            operationId = "draftBlockInterview",
            summary = "Draft the block",
            description = "From the choices and answers, with the defaults for anything not answered. Checked before"
                    + " it comes back (FR-TRN-38); a session running more than 10% over the length chosen goes back to"
                    + " the coach to trim. Takes several seconds.")
    BlockInterviewApi.BlockInterviewView draft(CurrentUser user, @PathVariable UUID id) {
        return interviews.draft(user.id(), id);
    }

    @PostMapping("/{id}/refine")
    @Operation(
            operationId = "refineBlockInterview",
            summary = "Change the drafted block as you ask",
            description = "The whole block comes back with what changed (FR-TRN-36). Takes several seconds.")
    BlockInterviewApi.BlockInterviewView refine(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody BlockInterviewApi.RefineBlockRequest request) {
        return interviews.refine(user.id(), id, request.text());
    }

    @PostMapping("/{id}/undo")
    @Operation(operationId = "undoBlockInterview", summary = "Go back to the version before the latest")
    BlockInterviewApi.BlockInterviewView undo(CurrentUser user, @PathVariable UUID id) {
        return interviews.undo(user.id(), id);
    }

    @PostMapping("/{id}/use")
    @Operation(
            operationId = "useBlockInterview",
            summary = "Use the drafted block: open it in the builder, unsaved",
            description = "Starter exercises in it join your library, as for a split. Nothing is saved as a block until"
                    + " you create it. The interview is done.")
    BlockApi.BlockDraft use(CurrentUser user, @PathVariable UUID id) {
        return interviews.use(user.id(), id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "discardBlockInterview", summary = "Throw a block interview away")
    void discard(CurrentUser user, @PathVariable UUID id) {
        interviews.discard(user.id(), id);
    }
}
