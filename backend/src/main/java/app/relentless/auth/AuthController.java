package app.relentless.auth;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth", description = "Registration and sign-in (FR-ACC-01, FR-ACC-02)")
@SecurityRequirements
class AuthController {

    private final AuthService auth;
    private final SessionService sessions;

    AuthController(AuthService auth, SessionService sessions) {
        this.auth = auth;
        this.sessions = sessions;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an account with an invite code, and sign in")
    TokenResponse register(@Valid @RequestBody AuthRequests.RegisterRequest request, HttpServletRequest http) {
        return auth.register(request, http.getRemoteAddr());
    }

    @PostMapping("/login")
    @Operation(summary = "Sign in with email and password")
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
