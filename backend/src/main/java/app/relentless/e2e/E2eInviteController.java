package app.relentless.e2e;

import app.relentless.auth.InviteService;
import io.swagger.v3.oas.annotations.Hidden;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Hands out invite codes in the end-to-end stack (TEST-STRATEGY §5.4), so each browser journey or
 * contract test can create an account of its own. Only the {@code e2e} profile has it, and it's
 * left out of the API document.
 */
@Hidden
@RestController
@Profile(E2eGuard.PROFILE)
final class E2eInviteController {

    private final InviteService invites;

    E2eInviteController(InviteService invites, Environment environment) {
        E2eGuard.refuseProd(environment);
        this.invites = invites;
    }

    record E2eInvite(String code) {}

    @PostMapping("/api/v1/auth/e2e/invites")
    @ResponseStatus(HttpStatus.CREATED)
    E2eInvite mint() {
        return new E2eInvite(invites.mint(Duration.ofHours(1)).code());
    }
}
