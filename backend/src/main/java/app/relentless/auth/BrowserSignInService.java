package app.relentless.auth;

import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import app.relentless.user.AppUser;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Sign-in through the browser (D59): Microsoft everywhere, and Apple on Android and the web, where
 * Apple has no sign-in sheet.
 *
 * <ol>
 *   <li>The app or the web makes a random verifier and opens {@code /browser/{provider}/start} with
 *       its SHA-256 (the challenge), much like PKCE. The server sends the browser to the provider
 *       with a sealed {@code state} that holds the challenge and a fresh nonce.
 *   <li>The provider posts its ID token back to {@code /browser/{provider}/callback}. The server
 *       checks it, and sends the browser back to the app or the web with a sealed ticket that holds
 *       who the person is.
 *   <li>The app or the web hands in the ticket with the verifier, and is signed in, linked or
 *       confirmed. Only the one that started can, so a ticket caught on the way (an app that claims
 *       the same link, or a link sent to someone) is no use, and nobody can be signed in to someone
 *       else's account by a link.
 * </ol>
 *
 * <p>Nothing is kept on the server between the steps; state and ticket are short-lived.
 */
@Service
public class BrowserSignInService {

    static final String STATE = "state";
    static final String TICKET = "ticket";
    private static final Pattern CHALLENGE = Pattern.compile("[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The providers signed in to through the browser. */
    public enum Provider {
        MICROSOFT,
        APPLE;

        String path() {
            return name().toLowerCase(Locale.ROOT);
        }

        static Optional<Provider> of(String path) {
            for (Provider provider : values()) {
                if (provider.path().equals(path)) {
                    return Optional.of(provider);
                }
            }
            return Optional.empty();
        }
    }

    /** Where the browser goes back to: the web client, or the phone app. */
    public enum Client {
        WEB,
        APP;

        static Optional<Client> of(String value) {
            return "web".equals(value) ? Optional.of(WEB) : "app".equals(value) ? Optional.of(APP) : Optional.empty();
        }
    }

    /** The {@code state} sent to the provider. */
    record State(Provider provider, Client client, String challenge, String nonce, long expiresAt) {}

    /** Who the provider says the person is, handed back through the browser. */
    record Ticket(
            Provider provider,
            Client client,
            String challenge,
            String subject,
            String email,
            boolean emailVerified,
            boolean privateRelay,
            String audience,
            String appleCode,
            String redirectUri,
            String givenName,
            long expiresAt) {

        MicrosoftIdentity microsoft() {
            return new MicrosoftIdentity(subject, email, emailVerified);
        }

        AppleIdentity apple() {
            return new AppleIdentity(subject, audience, email, emailVerified, privateRelay);
        }

        AppleSignInService.AppleCode appleAuthorizationCode() {
            return new AppleSignInService.AppleCode(appleCode, redirectUri);
        }
    }

    private final AuthProperties properties;
    private final BrowserSignInSeal seal;
    private final MicrosoftIdTokenVerifier microsoftVerifier;
    private final AppleIdTokenVerifier appleVerifier;
    private final AppleTokens appleTokens;
    private final MicrosoftSignInService microsoft;
    private final AppleSignInService apple;
    private final FailedAttemptLimiter limiter;
    private final AuditService audit;
    private final JsonMapper json;
    private final Clock clock;

    BrowserSignInService(
            AuthProperties properties,
            BrowserSignInSeal seal,
            MicrosoftIdTokenVerifier microsoftVerifier,
            AppleIdTokenVerifier appleVerifier,
            AppleTokens appleTokens,
            MicrosoftSignInService microsoft,
            AppleSignInService apple,
            FailedAttemptLimiter limiter,
            AuditService audit,
            JsonMapper json,
            Clock clock) {
        this.properties = properties;
        this.seal = seal;
        this.microsoftVerifier = microsoftVerifier;
        this.appleVerifier = appleVerifier;
        this.appleTokens = appleTokens;
        this.microsoft = microsoft;
        this.apple = apple;
        this.limiter = limiter;
        this.audit = audit;
        this.json = json;
        this.clock = clock;
    }

    /** Whether each provider can be used through the browser, so the app and the web hide the rest. */
    public boolean available(Provider provider) {
        return switch (provider) {
            case MICROSOFT -> properties.microsoft().configured();
            case APPLE -> StringUtils.hasText(properties.apple().servicesId()) && appleTokens.available();
        };
    }

    /**
     * Where to send the browser to sign in with the provider, or straight back with an error.
     *
     * @param serverUrl the API's public address, such as {@code https://example.run.app}
     */
    public URI start(String providerPath, String clientName, String challenge, String serverUrl) {
        // Read before anything the request decides, as they're only addresses: CodeQL otherwise takes
        // a getter named "authorize" behind a request-driven branch for a skipped security check.
        String microsoftEndpoint = properties.microsoft().authorizeUri();
        String appleEndpoint = properties.apple().authorizeUri();
        Client client = Client.of(clientName).orElse(Client.WEB);
        Optional<Provider> provider = Provider.of(providerPath);
        if (provider.isEmpty() || Client.of(clientName).isEmpty()) {
            return back(client, "failed");
        }
        if (!available(provider.get())) {
            return back(client, "unavailable");
        }
        if (challenge == null || !CHALLENGE.matcher(challenge).matches()) {
            return back(client, "failed");
        }
        String nonce = random();
        String state = seal.seal(
                STATE,
                new State(
                        provider.get(),
                        client,
                        challenge,
                        nonce,
                        now() + seconds(properties.browser().stateTtl())));
        String redirectUri = callbackUri(serverUrl, provider.get());
        UriComponentsBuilder uri = switch (provider.get()) {
            case MICROSOFT ->
                UriComponentsBuilder.fromUriString(microsoftEndpoint)
                        .queryParam(
                                "client_id", properties.microsoft().clientId().strip())
                        .queryParam("response_type", "id_token")
                        .queryParam("response_mode", "form_post")
                        .queryParam("scope", "openid profile email")
                        .queryParam("prompt", "select_account");
            // Apple's web sign-in puts the nonce it's given into the token, so it gets the SHA-256, as
            // the iPhone's sheet does, and the same verifier checks both.
            case APPLE ->
                UriComponentsBuilder.fromUriString(appleEndpoint)
                        .queryParam("client_id", properties.apple().servicesId().strip())
                        .queryParam("response_type", "code id_token")
                        .queryParam("response_mode", "form_post")
                        .queryParam("scope", "name email");
        };
        String sentNonce = provider.get() == Provider.APPLE ? AppleJwksIdTokenVerifier.sha256Hex(nonce) : nonce;
        return uri.queryParam("redirect_uri", redirectUri)
                .queryParam("state", state)
                .queryParam("nonce", sentNonce)
                .encode()
                .build()
                .toUri();
    }

    /**
     * Checks what the provider posted back, and where to send the browser: back to the app or the
     * web with a ticket, or with an error ({@code cancelled}, {@code failed}, {@code too-many} or
     * {@code unavailable}).
     */
    @Transactional
    public URI callback(String providerPath, Map<String, String> form, String serverUrl, String clientAddress) {
        Optional<State> opened = seal.open(STATE, form.get("state"), State.class);
        Optional<Provider> provider = Provider.of(providerPath);
        if (opened.isEmpty()
                || provider.isEmpty()
                || opened.get().provider() != provider.get()
                || opened.get().expiresAt() < now()) {
            return back(opened.map(State::client).orElse(Client.WEB), "failed");
        }
        State state = opened.get();
        String error = form.get("error");
        if (StringUtils.hasText(error)) {
            boolean cancelled = error.equals("access_denied") || error.equals("user_cancelled_authorize");
            return back(state.client(), cancelled ? "cancelled" : "failed");
        }
        try {
            limiter.checkAllowed(null, clientAddress);
        } catch (TooManyAttemptsException e) {
            return back(state.client(), "too-many");
        }
        long expiresAt = now() + seconds(properties.browser().ticketTtl());
        Ticket ticket;
        try {
            ticket = switch (state.provider()) {
                case MICROSOFT -> {
                    MicrosoftIdentity identity = microsoftVerifier.verify(form.get("id_token"), state.nonce());
                    yield new Ticket(
                            Provider.MICROSOFT,
                            state.client(),
                            state.challenge(),
                            identity.subject(),
                            identity.email(),
                            identity.emailVerified(),
                            false,
                            null,
                            null,
                            null,
                            null,
                            expiresAt);
                }
                case APPLE -> {
                    AppleIdentity identity = appleVerifier.verify(form.get("id_token"), state.nonce());
                    yield new Ticket(
                            Provider.APPLE,
                            state.client(),
                            state.challenge(),
                            identity.subject(),
                            identity.email(),
                            identity.emailVerified(),
                            identity.privateRelay(),
                            identity.audience(),
                            form.get("code"),
                            callbackUri(serverUrl, Provider.APPLE),
                            appleGivenName(form.get("user")),
                            expiresAt);
                }
            };
        } catch (InvalidMicrosoftTokenException | InvalidAppleTokenException e) {
            failed(clientAddress);
            return back(state.client(), "failed");
        } catch (MicrosoftSignInUnavailableException | AppleSignInUnavailableException e) {
            return back(state.client(), "unavailable");
        }
        return back(state.client(), "ticket", seal.seal(TICKET, ticket));
    }

    /**
     * Signs in with a ticket. With an invite, from the app, an identity with no account gets one;
     * the web never makes one, so there it's 403.
     */
    @Transactional(
            noRollbackFor = {
                InvalidBrowserTicketException.class,
                InvalidInviteException.class,
                InvalidMicrosoftTokenException.class,
                InvalidAppleTokenException.class
            })
    public TokenResponse signIn(
            String ticketValue,
            String verifier,
            Client client,
            NewAccount newAccount,
            String clientAddress,
            SessionKind kind,
            String device) {
        Ticket ticket = open(ticketValue, verifier, client, clientAddress);
        NewAccount account = newAccount;
        if (!StringUtils.hasText(newAccount.preferredName()) && StringUtils.hasText(ticket.givenName())) {
            // Apple gives the name only the first time; it's offered as the name the coach uses.
            account = new NewAccount(newAccount.inviteCode(), newAccount.timezone(), ticket.givenName());
        }
        return switch (ticket.provider()) {
            case MICROSOFT -> {
                checkAvailable(Provider.MICROSOFT);
                yield microsoft.signIn(ticket.microsoft(), account, clientAddress, kind, device);
            }
            case APPLE ->
                apple.signInVerified(
                        ticket.apple(), ticket.appleAuthorizationCode(), account, clientAddress, kind, device);
        };
    }

    /** Links the ticket's Microsoft or Apple account to the signed-in user's account. */
    @Transactional(noRollbackFor = InvalidBrowserTicketException.class)
    public void link(UUID userId, String ticketValue, String verifier, String clientAddress) {
        Ticket ticket = open(ticketValue, verifier, null, clientAddress);
        switch (ticket.provider()) {
            case MICROSOFT -> {
                checkAvailable(Provider.MICROSOFT);
                microsoft.link(userId, ticket.microsoft());
            }
            case APPLE -> apple.linkVerified(userId, ticket.apple(), ticket.appleAuthorizationCode());
        }
    }

    /**
     * Whether a fresh browser sign-in is to the user's own linked Microsoft or Apple account, to
     * confirm something drastic such as deleting the account (FR-DATA-03). Never throws for a bad
     * ticket: the answer is just no.
     */
    public boolean confirms(AppUser user, String ticketValue, String verifier, String clientAddress) {
        if (!StringUtils.hasText(ticketValue) || !StringUtils.hasText(verifier)) {
            return false;
        }
        try {
            Ticket ticket = open(ticketValue, verifier, null, clientAddress);
            return switch (ticket.provider()) {
                case MICROSOFT -> microsoft.confirms(user, ticket.microsoft());
                case APPLE -> ticket.subject().equals(user.getAppleSubject());
            };
        } catch (InvalidBrowserTicketException e) {
            return false;
        }
    }

    private Ticket open(String ticketValue, String verifier, Client client, String clientAddress) {
        limiter.checkAllowed(null, clientAddress);
        Optional<Ticket> ticket = seal.open(TICKET, ticketValue, Ticket.class);
        boolean ok = ticket.isPresent()
                && ticket.get().expiresAt() >= now()
                && (client == null || ticket.get().client() == client)
                && verifier != null
                && MessageDigest.isEqual(
                        challenge(verifier).getBytes(StandardCharsets.US_ASCII),
                        ticket.get().challenge().getBytes(StandardCharsets.US_ASCII));
        if (!ok) {
            failed(clientAddress);
            throw new InvalidBrowserTicketException();
        }
        return ticket.get();
    }

    private void checkAvailable(Provider provider) {
        if (!available(provider)) {
            throw provider == Provider.MICROSOFT
                    ? new MicrosoftSignInUnavailableException()
                    : new AppleSignInUnavailableException();
        }
    }

    private void failed(String clientAddress) {
        limiter.recordFailure(null, clientAddress);
        audit.record(null, AuditActor.USER, AuditAction.AUTH_LOGIN_FAILED, "app_user", null);
    }

    /** The provider's return address, which must match what's registered with it exactly. */
    String callbackUri(String serverUrl, Provider provider) {
        String base = StringUtils.hasText(properties.browser().publicUrl())
                ? properties.browser().publicUrl().strip()
                : serverUrl;
        if (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base + "/api/v1/auth/browser/" + provider.path() + "/callback";
    }

    private URI back(Client client, String error) {
        return back(client, "error", error);
    }

    /**
     * The app gets its custom address with a query. The web gets its own page with a fragment, which
     * the browser never sends to a server, so the ticket stays out of every log.
     */
    private URI back(Client client, String name, String value) {
        if (client == Client.APP) {
            return UriComponentsBuilder.fromUriString(properties.browser().appReturnUrl())
                    .queryParam(name, value)
                    .build()
                    .toUri();
        }
        return URI.create("/#signin-" + name + "=" + value);
    }

    /** Apple posts the person's name, as JSON, only the first time they sign in to the app. */
    private String appleGivenName(String user) {
        if (!StringUtils.hasText(user) || user.length() > 4096) {
            return null;
        }
        try {
            JsonNode first = json.readTree(user).path("name").path("firstName");
            String name = first.isString() ? first.asString().strip() : "";
            return name.isEmpty() || name.length() > 50 ? null : name;
        } catch (JacksonException e) {
            return null;
        }
    }

    /** The challenge for a verifier: its SHA-256, base64url without padding, as PKCE's S256. */
    static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder()
                    .withoutPadding()
                    .encodeToString(
                            MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from this Java runtime", e);
        }
    }

    private static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }

    private static long seconds(java.time.Duration duration) {
        return duration.toSeconds();
    }
}
