package app.relentless.auth;

import app.relentless.common.validation.TimeZoneId;
import app.relentless.common.web.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

/**
 * Sign-in through the browser, for Microsoft and for Apple outside the iPhone (D58). See {@link
 * BrowserSignInService} for the steps. The web hands its ticket to {@link WebAuthController}.
 */
@RestController
@RequestMapping("/api/v1/auth/browser")
@Tag(name = "Auth")
class BrowserSignInController {

    private final BrowserSignInService browser;

    BrowserSignInController(BrowserSignInService browser) {
        this.browser = browser;
    }

    /**
     * @param ticket what came back to the app from the browser
     * @param verifier the random value whose SHA-256 the app gave as the challenge
     * @param inviteCode needed only to create an account; without one, an identity with no
     *     Relentless account gets 403
     * @param timezone the phone's IANA time zone, for a new account
     * @param preferredName optional, for a new account; the name the coach uses
     */
    record BrowserSignInRequest(
            @NotBlank @Size(max = 8192) String ticket,
            @NotBlank @Size(min = 43, max = 128) String verifier,
            @Size(max = 64) String inviteCode,
            @NotBlank @TimeZoneId String timezone,
            @Size(min = 1, max = 50) String preferredName) {

        @Override
        public String toString() {
            return "BrowserSignInRequest[ticket=***, verifier=***, inviteCode=***, timezone=" + timezone + "]";
        }
    }

    /** A ticket and its verifier, to link the account it names. */
    record BrowserLinkRequest(
            @NotBlank @Size(max = 8192) String ticket,
            @NotBlank @Size(min = 43, max = 128) String verifier) {

        @Override
        public String toString() {
            return "BrowserLinkRequest[***]";
        }
    }

    @GetMapping("/{provider}/start")
    @SecurityRequirements
    @Operation(
            summary = "Start signing in through the browser",
            description = "Opened in a browser, not called: sends it to Microsoft or Apple. When that's done, the"
                    + " browser comes back to the app (client=app) or the web (client=web) with a ticket, or with"
                    + " an error: cancelled, failed, too-many or unavailable.")
    ResponseEntity<Void> start(
            @Parameter(description = "microsoft or apple") @PathVariable String provider,
            @Parameter(description = "app or web") @RequestParam String client,
            @Parameter(description = "base64url SHA-256 of a random verifier the client keeps")
                    @RequestParam(required = false)
                    String challenge) {
        return redirect(browser.start(provider, client, challenge, serverUrl()));
    }

    @PostMapping(path = "/{provider}/callback", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    @SecurityRequirements
    @Operation(
            summary = "Where Microsoft or Apple posts its answer",
            description = "Called by the provider through the browser, never by the app.")
    ResponseEntity<Void> callback(
            @PathVariable String provider, @RequestParam Map<String, String> form, HttpServletRequest http) {
        return redirect(browser.callback(provider, form, serverUrl(), http.getRemoteAddr()));
    }

    @PostMapping("/sign-in")
    @SecurityRequirements
    @Operation(
            summary = "Sign in with a ticket from the browser",
            description = "Signs in the account linked to the Microsoft or Apple account in the ticket. An account"
                    + " with the same email that the provider vouches for is linked on the way. With no Relentless"
                    + " account, an invite code makes one; without it the answer is 403. 401 for a ticket that"
                    + " has run out, or a verifier that doesn't match.")
    TokenResponse browserSignIn(@Valid @RequestBody BrowserSignInRequest request, HttpServletRequest http) {
        return browser.signIn(
                request.ticket(),
                request.verifier(),
                BrowserSignInService.Client.APP,
                new NewAccount(request.inviteCode(), request.timezone(), request.preferredName()),
                http.getRemoteAddr(),
                SessionKind.APP,
                null);
    }

    @PostMapping("/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Link your account to the Microsoft or Apple account in a ticket",
            description = "Signs in with it from then on, beside the others. One linked to another Relentless"
                    + " account can't be linked (409). Ends the password of an account made before Google"
                    + " sign-in.")
    void browserLink(CurrentUser user, @Valid @RequestBody BrowserLinkRequest request, HttpServletRequest http) {
        browser.link(user.id(), request.ticket(), request.verifier(), http.getRemoteAddr());
    }

    private static ResponseEntity<Void> redirect(URI location) {
        return ResponseEntity.status(HttpStatus.SEE_OTHER)
                .header(HttpHeaders.LOCATION, location.toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header("Referrer-Policy", "no-referrer")
                .build();
    }

    private static String serverUrl() {
        return ServletUriComponentsBuilder.fromCurrentContextPath().build().toUriString();
    }
}
