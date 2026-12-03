package app.relentless.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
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

@RestController
@RequestMapping("/api/v1/auth")
@Tag(
        name = "Auth",
        description = "Sign in with Google, Apple or Microsoft, registration and sessions (FR-ACC-01, FR-ACC-02,"
                + " FR-IOS-02, D59)")
@SecurityRequirements
class AuthController {

    private final AuthService auth;
    private final GoogleSignInService google;
    private final AppleSignInService apple;
    private final SessionService sessions;
    private final DemoSignInService demo;

    AuthController(
            AuthService auth,
            GoogleSignInService google,
            AppleSignInService apple,
            SessionService sessions,
            DemoSignInService demo) {
        this.auth = auth;
        this.google = google;
        this.apple = apple;
        this.sessions = sessions;
        this.demo = demo;
    }

    @GetMapping("/demo")
    @Operation(
            operationId = "getDemoProfiles",
            summary = "The demo accounts to choose from",
            description = "Shared accounts of made-up people that anyone can open from the sign-in screen, with no"
                    + " password (FR-ACC-12). Empty, with enabled false, when the server offers none.")
    AuthRequests.DemoProfilesResponse demoProfiles() {
        return new AuthRequests.DemoProfilesResponse(
                demo.enabled(),
                demo.profiles().stream()
                        .map(p -> new AuthRequests.DemoProfileOption(p.id(), p.name(), p.summary()))
                        .toList());
    }

    @PostMapping("/demo")
    @Operation(
            operationId = "signInToDemo",
            summary = "Sign in to a demo account",
            description = "Opens the chosen demo profile's shared account (FR-ACC-12). It's built the first time it's"
                    + " opened, and moved forward to today when it was last opened on an earlier day. 404 when"
                    + " there's no such profile, 429 after too many demo sign-ins from one address.")
    TokenResponse signInToDemo(@Valid @RequestBody AuthRequests.DemoSignInRequest request, HttpServletRequest http) {
        return demo.signIn(request.profileId(), request.timezone(), SessionKind.APP, null, http.getRemoteAddr());
    }

    @PostMapping("/google")
    @Operation(
            summary = "Sign in with Google",
            description = "Signs in the account linked to the Google account. An account made before Google"
                    + " sign-in, with the same email that Google has verified, is linked on the way. A Google"
                    + " account with no Relentless account needs an invite code to make one: without it the"
                    + " answer is 403, and the app asks for the code.")
    TokenResponse google(@Valid @RequestBody AuthRequests.GoogleSignInRequest request, HttpServletRequest http) {
        return google.signIn(request, http.getRemoteAddr());
    }

    @PostMapping("/apple")
    @Operation(
            summary = "Sign in with Apple",
            description = "Signs in the account linked to the Apple account (FR-IOS-02). An account with the same"
                    + " email that Apple has verified is linked on the way, unless the email is one of Apple's"
                    + " private relay addresses: that account links from Settings while signed in. An Apple"
                    + " account with no Relentless account needs an invite code to make one: without it the"
                    + " answer is 403. 503 when Sign in with Apple isn't set up, and the app hides the button.")
    TokenResponse apple(@Valid @RequestBody AuthRequests.AppleSignInRequest request, HttpServletRequest http) {
        return apple.signIn(request, http.getRemoteAddr());
    }

    @PostMapping("/login")
    @Operation(
            summary = "Sign in with email and password",
            description = "Only for an account made before Google sign-in that isn't linked yet.")
    TokenResponse login(@Valid @RequestBody AuthRequests.LoginRequest request, HttpServletRequest http) {
        return auth.login(request, http.getRemoteAddr());
    }

    @PostMapping("/refresh")
    @Operation(summary = "Swap a refresh token for new tokens", description = "Each refresh token works once.")
    TokenResponse refresh(@Valid @RequestBody AuthRequests.RefreshTokenRequest request) {
        return sessions.refresh(request.refreshToken());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Sign out, ending the session the refresh token belongs to")
    void logout(@Valid @RequestBody AuthRequests.RefreshTokenRequest request) {
        sessions.logout(request.refreshToken());
    }
}
