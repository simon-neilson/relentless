package app.relentless.auth;

import app.relentless.common.demo.DemoUsers;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The one-time step that links an account made before Google sign-in to a Google account (FR-ACC-01). */
@RestController
@RequestMapping("/api/v1/auth/google/link")
@Tag(name = "Auth")
class GoogleLinkController {

    private final GoogleSignInService google;
    private final DemoUsers demoUsers;

    GoogleLinkController(GoogleSignInService google, DemoUsers demoUsers) {
        this.demoUsers = demoUsers;
        this.google = google;
    }

    @GetMapping
    @Operation(summary = "Whether your account is linked to a Google account")
    GoogleLinkStatus googleLinkStatus(CurrentUser user) {
        // A demo account is never linked, and never asked to be (FR-ACC-12).
        return new GoogleLinkStatus(google.isLinked(user.id()) || demoUsers.isDemo(user.id()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Link your account to a Google account",
            description = "Afterwards the account's password no longer works: Google is the only way in.")
    void linkGoogle(
            CurrentUser user, @Valid @RequestBody AuthRequests.GoogleLinkRequest request, HttpServletRequest http) {
        google.link(user.id(), request.idToken(), http.getRemoteAddr());
    }

    /** @param linked whether the account signs in with Google; true for a demo account, which can't link */
    record GoogleLinkStatus(boolean linked) {}
}
