package app.relentless.auth;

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

/** Links the signed-in account to an Apple account, from Settings → Sign-in methods (FR-IOS-02). */
@RestController
@RequestMapping("/api/v1/auth/apple/link")
@Tag(name = "Auth")
class AppleLinkController {

    private final AppleSignInService apple;

    AppleLinkController(AppleSignInService apple) {
        this.apple = apple;
    }

    @GetMapping
    @Operation(summary = "Whether your account is linked to an Apple account")
    AppleLinkStatus appleLinkStatus(CurrentUser user) {
        return new AppleLinkStatus(apple.isLinked(user.id()));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Link your account to an Apple account",
            description = "Signs in with Apple from then on, beside Google. An Apple account linked to another"
                    + " Relentless account can't be linked (409). Ends the password of an account made before"
                    + " Google sign-in, as linking Google does. 503 when Sign in with Apple isn't set up.")
    void linkApple(
            CurrentUser user, @Valid @RequestBody AuthRequests.AppleLinkRequest request, HttpServletRequest http) {
        apple.link(user.id(), request, http.getRemoteAddr());
    }

    /** @param linked whether the account signs in with Apple */
    record AppleLinkStatus(boolean linked) {}
}
