package app.relentless.auth;

import app.relentless.common.validation.TimeZoneId;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-in for the web client (FR-WEB-02, FR-WEB-03, SPEC §9.3).
 *
 * <p>The refresh token never reaches the page's code: it travels only in an {@code HttpOnly},
 * {@code Secure}, {@code SameSite=Strict} cookie scoped to these endpoints, and the access token is
 * returned in the body for the page to hold in memory. Every call needs the {@code
 * X-Relentless-Client: web/...} header. A cross-site form can't send a custom header, and a
 * cross-site script can't either without a CORS preflight this API never allows, so the cookie can't
 * be used from another site.
 */
@RestController
@RequestMapping("/api/v1/auth/web")
@Tag(
        name = "Auth",
        description = "Sign in with Google, Apple or Microsoft, registration and sessions (FR-ACC-01, FR-ACC-02,"
                + " FR-IOS-02, D59)")
@SecurityRequirements
class WebAuthController {

    static final String COOKIE = "__Secure-relentless-refresh";
    static final String COOKIE_PATH = "/api/v1/auth/web";
    static final String CLIENT_HEADER = "X-Relentless-Client";

    private final GoogleSignInService google;
    private final BrowserSignInService browser;
    private final SessionService sessions;
    private final DemoSignInService demo;

    WebAuthController(
            GoogleSignInService google, BrowserSignInService browser, SessionService sessions, DemoSignInService demo) {
        this.google = google;
        this.browser = browser;
        this.sessions = sessions;
        this.demo = demo;
    }

    /**
     * @param idToken the Google ID token from Google's sign-in button, issued for the web client ID
     * @param timezone the browser's IANA time zone
     * @param sharedComputer end the session's cookie when the browser closes
     */
    record WebSignInRequest(
            @NotBlank @Size(max = 4096) String idToken,
            @NotBlank @TimeZoneId String timezone,
            boolean sharedComputer) {

        @Override
        public String toString() {
            return "WebSignInRequest[idToken=***, timezone=" + timezone + ", sharedComputer=" + sharedComputer + "]";
        }
    }

    /**
     * @param ticket what came back to the web from Microsoft's or Apple's sign-in (D59)
     * @param verifier the random value whose SHA-256 the page gave as the challenge
     * @param timezone the browser's IANA time zone
     * @param sharedComputer end the session's cookie when the browser closes
     */
    record WebBrowserSignInRequest(
            @NotBlank @Size(max = 8192) String ticket,
            @NotBlank @Size(min = 43, max = 128) String verifier,
            @NotBlank @TimeZoneId String timezone,
            boolean sharedComputer) {

        @Override
        public String toString() {
            return "WebBrowserSignInRequest[ticket=***, verifier=***, timezone=" + timezone + ", sharedComputer="
                    + sharedComputer + "]";
        }
    }

    /**
     * An access token for the web client. The refresh token is set as a cookie instead.
     *
     * @param expiresIn access-token lifetime in seconds
     */
    record WebAccessToken(String accessToken, String tokenType, long expiresIn) {

        static WebAccessToken of(TokenResponse tokens) {
            return new WebAccessToken(tokens.accessToken(), tokens.tokenType(), tokens.expiresIn());
        }

        @Override
        public String toString() {
            return "WebAccessToken[accessToken=***, expiresIn=" + expiresIn + "]";
        }
    }

    @PostMapping("/google")
    @Operation(
            summary = "Sign in to the web client with Google",
            description = "Only an existing account can sign in on the web: a Google account with no Relentless"
                    + " account gets 403 and is told to start in the app. The refresh token is set as an HttpOnly"
                    + " cookie; the access token is in the body.")
    WebAccessToken webSignIn(
            @Parameter(description = "web/<version>") @RequestHeader(CLIENT_HEADER) String client,
            @Parameter(hidden = true) @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent,
            @Valid @RequestBody WebSignInRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        requireWeb(client);
        TokenResponse tokens = google.signInToWeb(
                request.idToken(),
                request.timezone(),
                request.sharedComputer(),
                http.getRemoteAddr(),
                DeviceLabels.ofUserAgent(userAgent));
        setCookie(response, tokens, request.sharedComputer());
        return WebAccessToken.of(tokens);
    }

    @PostMapping("/browser")
    @Operation(
            summary = "Sign in to the web client with Microsoft or Apple",
            description = "Hands in the ticket that came back from the browser sign-in (D59). As with Google, only"
                    + " an existing account can sign in on the web: one with no Relentless account gets 403.")
    WebAccessToken webBrowserSignIn(
            @Parameter(description = "web/<version>") @RequestHeader(CLIENT_HEADER) String client,
            @Parameter(hidden = true) @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent,
            @Valid @RequestBody WebBrowserSignInRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        requireWeb(client);
        TokenResponse tokens = browser.signIn(
                request.ticket(),
                request.verifier(),
                BrowserSignInService.Client.WEB,
                new NewAccount(null, request.timezone(), null),
                http.getRemoteAddr(),
                SessionKind.web(request.sharedComputer()),
                DeviceLabels.ofUserAgent(userAgent));
        setCookie(response, tokens, request.sharedComputer());
        return WebAccessToken.of(tokens);
    }

    @PostMapping("/demo")
    @Operation(
            operationId = "webSignInToDemo",
            summary = "Sign in to a demo account on the web",
            description = "Opens the chosen demo profile's shared account (FR-ACC-12), as the app's demo sign-in"
                    + " does. The refresh token is set as an HttpOnly cookie; the access token is in the body.")
    WebAccessToken webSignInToDemo(
            @Parameter(description = "web/<version>") @RequestHeader(CLIENT_HEADER) String client,
            @Parameter(hidden = true) @RequestHeader(name = HttpHeaders.USER_AGENT, required = false) String userAgent,
            @Valid @RequestBody AuthRequests.WebDemoSignInRequest request,
            HttpServletRequest http,
            HttpServletResponse response) {
        requireWeb(client);
        TokenResponse tokens = demo.signIn(
                request.profileId(),
                request.timezone(),
                SessionKind.web(request.sharedComputer()),
                DeviceLabels.ofUserAgent(userAgent),
                http.getRemoteAddr());
        setCookie(response, tokens, request.sharedComputer());
        return WebAccessToken.of(tokens);
    }

    @PostMapping("/refresh")
    @Operation(
            summary = "Renew the web session",
            description = "Swaps the refresh cookie for a new one and returns a new access token. 401 when there's"
                    + " no session, and the page shows sign-in.")
    WebAccessToken webRefresh(
            @Parameter(description = "web/<version>") @RequestHeader(CLIENT_HEADER) String client,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        requireWeb(client);
        if (refreshToken == null || refreshToken.isBlank() || refreshToken.length() > 128) {
            throw new InvalidRefreshTokenException();
        }
        try {
            SessionService.Renewed renewed = sessions.refresh(refreshToken, true);
            setCookie(response, renewed.tokens(), renewed.kind().browserSession());
            return WebAccessToken.of(renewed.tokens());
        } catch (InvalidRefreshTokenException e) {
            clearCookie(response);
            throw e;
        }
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Sign out of the web client, ending its session and clearing the cookie")
    void webLogout(
            @Parameter(description = "web/<version>") @RequestHeader(CLIENT_HEADER) String client,
            @Parameter(hidden = true) @CookieValue(name = COOKIE, required = false) String refreshToken,
            HttpServletResponse response) {
        requireWeb(client);
        if (refreshToken != null && !refreshToken.isBlank() && refreshToken.length() <= 128) {
            sessions.logout(refreshToken);
        }
        clearCookie(response);
    }

    private static void requireWeb(String client) {
        if (client == null || !client.startsWith("web/")) {
            throw new ErrorResponseException(HttpStatus.FORBIDDEN);
        }
    }

    private static void setCookie(HttpServletResponse response, TokenResponse tokens, boolean browserSession) {
        ResponseCookie.ResponseCookieBuilder cookie = baseCookie(tokens.refreshToken());
        if (!browserSession) {
            cookie.maxAge(Duration.ofSeconds(tokens.refreshTokenExpiresIn()));
        }
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.build().toString());
    }

    private static void clearCookie(HttpServletResponse response) {
        response.addHeader(
                HttpHeaders.SET_COOKIE,
                baseCookie("").maxAge(Duration.ZERO).build().toString());
    }

    private static ResponseCookie.ResponseCookieBuilder baseCookie(String value) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(COOKIE_PATH);
    }
}
