package app.relentless.bodyphoto;

import app.relentless.common.web.CurrentUser;
import app.relentless.common.web.Problems;
import app.relentless.privacy.AuditActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Body progress photos (SPEC §4.17, §8.5). */
@RestController
@RequestMapping("/api/v1/body-photos")
@Tag(
        name = "Body photos",
        description = "Progress photos: processed on the server, only the processed image kept (§4.17)")
class BodyPhotoController {

    private final BodyPhotoService service;
    private final BodyPhotoAnalysisService analyses;

    BodyPhotoController(BodyPhotoService service, BodyPhotoAnalysisService analyses) {
        this.service = service;
        this.analyses = analyses;
    }

    @GetMapping("/consent")
    @Operation(operationId = "getBodyPhotoConsent", summary = "Whether body photos are agreed to (FR-PHOTO-01)")
    BodyPhotosApi.BodyPhotoConsentView consent(CurrentUser user) {
        return service.consent(user.id());
    }

    @PutMapping("/consent")
    @Operation(operationId = "grantBodyPhotoConsent", summary = "Agree to body photos")
    BodyPhotosApi.BodyPhotoConsentView grant(
            CurrentUser user, @Valid @RequestBody BodyPhotosApi.BodyPhotoConsentRequest request) {
        return service.grantConsent(user.id(), request.version());
    }

    @DeleteMapping("/consent")
    @Operation(
            operationId = "withdrawBodyPhotoConsent",
            summary = "Withdraw consent to body photos",
            description = "Erases every stored body photo for good.")
    BodyPhotosApi.BodyPhotoConsentView withdraw(CurrentUser user) {
        return service.withdrawConsent(user.id());
    }

    @PostMapping(
            value = "/process",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(
            operationId = "processBodyPhoto",
            summary = "Process a body photo, ready to save",
            description = "A JPEG or PNG under 10 MB. It's processed in memory and discarded: only the processed"
                    + " image is held, for 15 minutes, until it's saved with its token (FR-PHOTO-03). Poses and"
                    + " framing are best effort: a half-turned body, or one with its head or feet out of frame, is"
                    + " measured with a wider ±, and a body that clearly shows the other pose is measured as that"
                    + " one, the response's `pose`. Only a photo below the minimum is refused, with 422 and a"
                    + " `reason`: NO_BODY, NOT_WHOLE_BODY (shoulders or hips out of frame), TOO_FAR,"
                    + " MORE_THAN_ONE_PERSON, BLURRED, TOO_DARK or TOO_BRIGHT. What made it less certain, and"
                    + " Claude's check of the processed image when it runs, come back as `problems`: advice only.")
    BodyPhotosApi.BodyPhotoPreview process(
            CurrentUser user, @RequestPart("photo") MultipartFile photo, @RequestPart("pose") String pose) {
        BodyPose chosen;
        try {
            chosen = BodyPose.valueOf(pose.strip().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw Problems.badRequest("The pose is FRONT, SIDE or BACK.");
        }
        byte[] bytes;
        try {
            bytes = photo.getBytes();
        } catch (IOException e) {
            throw Problems.badRequest("The photo couldn't be read.");
        }
        return service.process(user.id(), bytes, chosen);
    }

    @PostMapping(
            value = "/add",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "addBodyPhoto",
            summary = "Add a photo from the gallery: find its pose, process it and save it (FR-PHOTO-11)",
            description = "A JPEG or PNG under 10 MB, sent one at a time. The pose is found from the body, best"
                    + " effort, and a photo that passes the minimum is saved with no preview. It's refused with 422"
                    + " and a `reason` as for processing. `occurredOn` is the day it was taken, 2026-03-14, or"
                    + " today when left out. Advice, including Claude's, comes back as `problems`.")
    BodyPhotosApi.BodyPhotoAdded add(
            CurrentUser user,
            @Parameter(description = "A retry with the same key returns the first result")
                    @RequestHeader(value = "Idempotency-Key", required = false)
                    String idempotencyKey,
            @RequestPart("photo") MultipartFile photo,
            @RequestPart(value = "occurredOn", required = false) String occurredOn) {
        LocalDate day;
        try {
            day = occurredOn == null || occurredOn.isBlank() ? null : LocalDate.parse(occurredOn.strip());
        } catch (java.time.format.DateTimeParseException e) {
            throw Problems.badRequest("The date is a day, like 2026-03-14.");
        }
        byte[] bytes;
        try {
            bytes = photo.getBytes();
        } catch (IOException e) {
            throw Problems.badRequest("The photo couldn't be read.");
        }
        return service.add(
                user.id(), bytes, day, idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "saveBodyPhoto", summary = "Save a processed body photo to the Log")
    BodyPhotosApi.BodyPhotoChangeResult save(
            CurrentUser user,
            @Parameter(description = "A retry with the same key returns the first result")
                    @RequestHeader(value = "Idempotency-Key", required = false)
                    String idempotencyKey,
            @Valid @RequestBody BodyPhotosApi.BodyPhotoSaveRequest request) {
        return service.save(
                user.id(), request, idempotencyKey == null || idempotencyKey.isBlank() ? null : idempotencyKey);
    }

    @GetMapping
    @Operation(operationId = "getBodyPhotos", summary = "Body photos dated in a range, oldest first")
    BodyPhotosApi.BodyPhotosResponse list(
            CurrentUser user,
            @RequestParam LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "false") boolean includeDeleted) {
        return service.list(user.id(), from, to, includeDeleted);
    }

    @GetMapping("/compare")
    @Operation(operationId = "compareBodyPhotos", summary = "Two photos of the same pose and the change between them")
    BodyPhotosApi.BodyPhotoComparison compare(CurrentUser user, @RequestParam UUID a, @RequestParam UUID b) {
        return service.compare(user.id(), a, b);
    }

    @PostMapping("/analysis")
    @Operation(
            operationId = "analyseBodyPhotos",
            summary = "Fat and muscle, compared between two photos of the same pose, or read from one (FR-PHOTO-12)",
            description = "The kept analysis when nothing it read has changed, at no cost; otherwise Claude reads the"
                    + " processed images now. When it can't, status says why and analysis is null.")
    BodyPhotosApi.BodyPhotoAnalysisResult analyse(
            CurrentUser user, @Valid @RequestBody BodyPhotosApi.BodyPhotoAnalysisRequest request) {
        return analyses.analyse(user.id(), request.photoId(), request.comparedWith(), true);
    }

    @GetMapping("/{id}")
    @Operation(operationId = "getBodyPhoto", summary = "One body photo's details and figures")
    BodyPhotosApi.BodyPhotoView get(CurrentUser user, @PathVariable UUID id) {
        return service.get(user.id(), id);
    }

    @GetMapping(value = "/{id}/image", produces = MediaType.IMAGE_PNG_VALUE)
    @Operation(
            operationId = "getBodyPhotoImage",
            summary = "The processed image, a PNG of grey and alpha",
            responses =
                    @ApiResponse(
                            responseCode = "200",
                            content =
                                    @Content(
                                            mediaType = "image/png",
                                            schema = @Schema(type = "string", format = "binary"))))
    ResponseEntity<byte[]> image(CurrentUser user, @PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .contentType(MediaType.IMAGE_PNG)
                .body(service.image(user.id(), id, AuditActor.USER));
    }

    @PatchMapping("/{id}")
    @Operation(operationId = "updateBodyPhoto", summary = "Change a body photo's date, time, pose or note")
    BodyPhotosApi.BodyPhotoChangeResult update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody BodyPhotosApi.BodyPhotoPatch patch) {
        return service.update(user.id(), id, patch);
    }

    @DeleteMapping("/{id}")
    @Operation(operationId = "deleteBodyPhoto", summary = "Delete a body photo; it can be restored until it's erased")
    BodyPhotosApi.BodyPhotoChangeResult delete(CurrentUser user, @PathVariable UUID id) {
        return service.delete(user.id(), id);
    }

    @PostMapping("/{id}/restore")
    @Operation(operationId = "restoreBodyPhoto", summary = "Restore a deleted body photo")
    BodyPhotosApi.BodyPhotoChangeResult restore(CurrentUser user, @PathVariable UUID id) {
        return service.restore(user.id(), id);
    }

    @DeleteMapping("/{id}/erase")
    @Operation(
            operationId = "eraseBodyPhoto",
            summary = "Erase a body photo for good",
            description = "Its image and figures are gone at once, and it can't be restored (FR-PHOTO-07).")
    BodyPhotosApi.BodyPhotoView erase(CurrentUser user, @PathVariable UUID id) {
        return service.erase(user.id(), id);
    }
}
