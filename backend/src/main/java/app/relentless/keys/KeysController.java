package app.relentless.keys;

import app.relentless.common.web.CurrentUser;
import app.relentless.keys.KeysApi.AddKeyCopyRequest;
import app.relentless.keys.KeysApi.KeyCopyView;
import app.relentless.keys.KeysApi.KeyStatusResponse;
import app.relentless.keys.KeysApi.RecoveryCodeResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Your key (SPEC §4.23, §8.5). In Private custody a request carries {@code X-Relentless-Key: <copy
 * id>.<secret>}; without a working one, anything that reads the account's data answers 423.
 */
@RestController
@RequestMapping("/api/v1/me/key")
@Tag(name = "Your key", description = "Who can unlock your data, and the copies of your key (FR-KEY-01 to FR-KEY-14)")
class KeysController {

    private final KeysService keys;

    KeysController(KeysService keys) {
        this.keys = keys;
    }

    @GetMapping
    @Operation(operationId = "getKey", summary = "Your key's custody and copies")
    KeyStatusResponse status(CurrentUser user) {
        return keys.status(user.id());
    }

    @PostMapping("/copies")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "addKeyCopy",
            summary = "Add this device's or a passkey's copy of your key",
            description = "A device's copy opens only for this session, and replaces any copy it had. In Private,"
                    + " the request must be unlocked (423 otherwise).")
    KeyCopyView addCopy(CurrentUser user, @Valid @RequestBody AddKeyCopyRequest request) {
        return keys.addCopy(user.id(), user.sessionId(), request);
    }

    @DeleteMapping("/copies/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "removeKeyCopy",
            summary = "Remove a copy of your key",
            description = "404 when there's no such copy; 409 for Relentless's own copy, or a Private account's last.")
    void removeCopy(CurrentUser user, @PathVariable UUID id) {
        if (!keys.removeCopy(user.id(), id)) {
            throw new ErrorResponseException(HttpStatus.NOT_FOUND);
        }
    }

    @PostMapping("/recovery-code")
    @Operation(
            operationId = "newRecoveryCode",
            summary = "Make a new recovery code",
            description = "Shown once. The old code stops working.")
    RecoveryCodeResponse newRecoveryCode(CurrentUser user) {
        return new RecoveryCodeResponse(keys.newRecoveryCode(user.id()));
    }

    @PostMapping("/private")
    @Operation(
            operationId = "goPrivate",
            summary = "Go Private: only your devices, passkey and recovery code can unlock your data",
            description = "Erases Relentless's copy of your key. 409 without a recovery code and a device or passkey"
                    + " copy; 404 while Private isn't offered.")
    KeyStatusResponse goPrivate(CurrentUser user) {
        return keys.goPrivate(user.id());
    }

    @PostMapping("/standard")
    @Operation(
            operationId = "goStandard",
            summary = "Go back to Standard: Relentless keeps a copy and can restore access",
            description = "The request must be unlocked (423 otherwise).")
    KeyStatusResponse goStandard(CurrentUser user) {
        return keys.goStandard(user.id());
    }

    @PostMapping("/approvals")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(
            operationId = "startKeyApproval",
            summary = "Ask to be approved from a device that's unlocked",
            description = "For a signed-in device that holds no copy of the key (FR-KEY-05). Gives a six-digit code"
                    + " that lasts 10 minutes. A new request replaces this device's old one.")
    KeysApi.KeyApprovalStarted startApproval(
            CurrentUser user, @Valid @RequestBody KeysApi.StartKeyApprovalRequest request) {
        return keys.startApproval(user.id(), user.sessionId(), request);
    }

    @PostMapping("/approvals/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "approveKeyApproval",
            summary = "Approve a new device by the code it shows",
            description = "The request must be unlocked (423 otherwise). 404 when no waiting device shows that code;"
                    + " five wrong codes void every waiting request.")
    void approve(CurrentUser user, @Valid @RequestBody KeysApi.ApproveKeyRequest request) {
        if (!keys.approve(user.id(), request.code())) {
            throw new ErrorResponseException(HttpStatus.NOT_FOUND);
        }
    }

    @GetMapping("/approvals/{id}")
    @Operation(
            operationId = "getKeyApproval",
            summary = "Collect this device's request",
            description = "Only the device that asked can collect it. Once approved, the sealed copy is given once.")
    KeysApi.KeyApprovalView collect(CurrentUser user, @PathVariable UUID id) {
        return keys.collect(user.id(), user.sessionId(), id);
    }
}
