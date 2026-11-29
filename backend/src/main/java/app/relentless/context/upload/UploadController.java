package app.relentless.context.upload;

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
@RequestMapping("/api/v1/context/uploads")
@Tag(name = "Uploads", description = "Documents and pasted text sorted into your sections (FR-INT-07)")
class UploadController {

    private final UploadService uploads;

    UploadController(UploadService uploads) {
        this.uploads = uploads;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createUpload",
            summary = "Upload a document or paste text",
            description = "PDF, Word (.docx), Markdown or plain text, up to 10 MB, or pasted text. The coach sorts it"
                    + " into your sections as proposals to review; nothing changes in a section until you accept one."
                    + " The upload itself isn't kept. Takes up to a minute.")
    UploadApi.UploadView upload(CurrentUser user, @Valid @RequestBody UploadApi.UploadRequest request) {
        return uploads.upload(user.id(), request);
    }

    @GetMapping
    @Operation(operationId = "getOpenUploads", summary = "Uploads waiting for review")
    UploadApi.UploadsResponse open(CurrentUser user) {
        return uploads.open(user.id());
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getUpload", summary = "An upload and its proposals")
    UploadApi.UploadView get(CurrentUser user, @PathVariable UUID id) {
        return uploads.get(user.id(), id);
    }

    @PostMapping("/{id}/proposals/{position}/apply")
    @Operation(
            operationId = "applyUploadProposal",
            summary = "Accept a proposal into its section",
            description = "As you've edited it, added after the section's text or replacing it, as a new version."
                    + " The checklist items it covers are marked.")
    UploadApi.UploadView apply(
            CurrentUser user,
            @PathVariable UUID id,
            @PathVariable int position,
            @Valid @RequestBody UploadApi.ApplyRequest request) {
        return uploads.apply(user.id(), id, position, request);
    }

    @PostMapping("/{id}/proposals/{position}/dismiss")
    @Operation(operationId = "dismissUploadProposal", summary = "Leave a proposal out")
    UploadApi.UploadView dismiss(CurrentUser user, @PathVariable UUID id, @PathVariable int position) {
        return uploads.dismiss(user.id(), id, position);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "discardUpload", summary = "Throw an upload's proposals away")
    void discard(CurrentUser user, @PathVariable UUID id) {
        uploads.discard(user.id(), id);
    }
}
