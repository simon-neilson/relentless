package app.relentless.auth;

import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Signed-in devices (FR-WEB-04): the phones and browsers signed in to the account. */
@RestController
@RequestMapping("/api/v1/me/sessions")
@Tag(
        name = "Auth",
        description = "Sign in with Google, Apple or Microsoft, registration and sessions (FR-ACC-01, FR-ACC-02,"
                + " FR-IOS-02, D59)")
class SignedInDevicesController {

    private final SessionService sessions;

    SignedInDevicesController(SessionService sessions) {
        this.sessions = sessions;
    }

    @GetMapping
    @Operation(
            operationId = "listSignedInDevices",
            summary = "List the phones and browsers signed in to your account",
            description = "The one asking first, then the most recently used.")
    List<SignedInDevice> list(CurrentUser user) {
        return sessions.devices(user.id(), user.sessionId());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            operationId = "signOutDevice",
            summary = "Sign a phone or browser out",
            description = "Ends that session at once, so its next call is refused. 404 when no such session is"
                    + " signed in.")
    void signOut(CurrentUser user, @PathVariable UUID id) {
        if (!sessions.signOut(user.id(), id)) {
            throw new ErrorResponseException(HttpStatus.NOT_FOUND);
        }
    }
}
