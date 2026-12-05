package app.relentless.sharing;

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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/me/shares")
@Tag(name = "Sharing", description = "Who can see part of your record, and what (SPEC §4.26, FR-SHR-03, FR-SHR-04)")
class SharingController {

    private final ShareService shares;

    SharingController(ShareService shares) {
        this.shares = shares;
    }

    @GetMapping
    @Operation(
            operationId = "getShares",
            summary = "Everyone who can see part of your record",
            description = "Each manager, what they see, since when and when they last looked.")
    SharingApi.SharingResponse list(CurrentUser user) {
        return shares.list(user.id());
    }

    @PostMapping("/preview")
    @Operation(
            operationId = "previewShare",
            summary = "What a code asks to see",
            description = "Who is asking and what for, with your categories to choose from. Nothing is shared."
                    + " 404 for a code that isn't recognised; 429 after too many.")
    SharingApi.SharingPreview preview(CurrentUser user, @Valid @RequestBody SharingApi.SharingCodeRequest request) {
        return shares.preview(user.id(), request.code());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "createShare",
            summary = "Share with the manager whose code this is",
            description = "Only the areas chosen. Records the share consent. 409 if you already share with them,"
                    + " or share with the most people there can be, or your account is Private.")
    SharingApi.SharingEntry create(CurrentUser user, @Valid @RequestBody SharingApi.SharingCreateRequest request) {
        return shares.create(user.id(), request);
    }

    @PatchMapping("/{id}")
    @Operation(operationId = "updateShare", summary = "Change what a manager sees")
    SharingApi.SharingEntry update(
            CurrentUser user, @PathVariable UUID id, @Valid @RequestBody SharingApi.SharingUpdateRequest request) {
        return shares.update(user.id(), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "stopShare",
            summary = "Stop sharing with a manager",
            description = "Their access ends on their next request, and the consent is withdrawn.")
    void stop(CurrentUser user, @PathVariable UUID id) {
        shares.stop(user.id(), id);
    }

    @GetMapping("/{id}/views")
    @Operation(operationId = "getShareViews", summary = "When a manager looked, over the last 90 days")
    SharingApi.SharingLooksResponse looks(CurrentUser user, @PathVariable UUID id) {
        return shares.looks(user.id(), id);
    }
}
