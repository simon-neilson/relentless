package app.relentless.ownai;

import app.relentless.common.crypto.FieldCipher;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.consent.ConsentKind;
import app.relentless.consent.ConsentProperties;
import app.relentless.consent.ConsentService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.ErrorResponseException;
import tools.jackson.databind.JsonNode;

/**
 * A person's own AI (SPEC §4.24): connecting it, checking it, changing it and disconnecting it,
 * with the key kept encrypted under the person's data key and never returned (FR-OWN-06). Calls to
 * the provider happen outside any database transaction.
 */
@Service
public class OwnAiService {

    private static final Logger log = LoggerFactory.getLogger(OwnAiService.class);
    static final String KEY_FIELD = "own_ai_connection.api_key";
    static final String URL_FIELD = "own_ai_connection.base_url";
    private static final String ENTITY = "own_ai_connection";
    /** A working connection's last-ok time is written at most this often. */
    private static final Duration OK_EVERY = Duration.ofMinutes(5);

    private final OwnAiProperties properties;
    private final ProviderCatalogue providers;
    private final OwnAiConnectionRepository connections;
    private final FieldCipher cipher;
    private final ConsentService consents;
    private final ConsentProperties consentVersions;
    private final AuditService audit;
    private final RowLevelSecurity rowLevelSecurity;
    private final AddressPolicy addresses;
    private final AbilityCheck abilityCheck;
    private final OwnAiClient client;
    private final TransactionTemplate transactions;
    private final Clock clock;

    OwnAiService(
            OwnAiProperties properties,
            ProviderCatalogue providers,
            OwnAiConnectionRepository connections,
            FieldCipher cipher,
            ConsentService consents,
            ConsentProperties consentVersions,
            AuditService audit,
            RowLevelSecurity rowLevelSecurity,
            ProviderHttp http,
            AbilityCheck abilityCheck,
            OwnAiClient client,
            TransactionTemplate transactions,
            Clock clock) {
        this.properties = properties;
        this.providers = providers;
        this.connections = connections;
        this.cipher = cipher;
        this.consents = consents;
        this.consentVersions = consentVersions;
        this.audit = audit;
        this.rowLevelSecurity = rowLevelSecurity;
        this.addresses = http.policy();
        this.abilityCheck = abilityCheck;
        this.client = client;
        this.transactions = transactions;
        this.clock = clock;
    }

    public boolean enabled() {
        return properties.enabled();
    }

    /**
     * Where a person's own AI stands, from its last calls, for connection health (FR-OWN-05).
     *
     * @param providerLabel such as "OpenAI"; never a self-hosted address
     */
    public record Health(
            String providerLabel,
            @Nullable Instant lastOkAt,
            OwnAiException.@Nullable Reason lastFailure,
            @Nullable Instant lastFailureAt) {}

    /** A provider's name for people, such as "OpenAI"; the id when it isn't in the catalogue. */
    public String providerLabel(String providerId) {
        return providers.find(providerId).map(ProviderCatalogue.Provider::label).orElse(providerId);
    }

    /**
     * The person's connection's last calls. Runs in the caller's transaction, with the person
     * already bound for row-level security. Empty when none is connected or the feature is off.
     */
    public Optional<Health> health(UUID userId) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        return connections
                .findByUserId(userId)
                .map(c -> new Health(
                        providers
                                .find(c.getProvider())
                                .map(ProviderCatalogue.Provider::label)
                                .orElse(c.getProvider()),
                        c.getLastOkAt(),
                        c.getLastFailureCode() == null ? null : OwnAiException.Reason.valueOf(c.getLastFailureCode()),
                        c.getLastFailureAt()));
    }

    public OwnAiApi.Status status(UUID userId) {
        int version = consentVersions.currentVersion(ConsentKind.OWN_AI);
        if (!properties.enabled()) {
            return new OwnAiApi.Status(false, version, List.of(), null);
        }
        return bound(
                userId,
                true,
                () -> new OwnAiApi.Status(
                        true,
                        version,
                        providers.all().stream().map(OwnAiService::view).toList(),
                        connections
                                .findByUserId(userId)
                                .map(c -> view(userId, c))
                                .orElse(null)));
    }

    /**
     * Checks the models on the key or address given, then saves the connection (FR-OWN-03). A key
     * that's refused, or a model that can't answer, isn't saved.
     */
    public OwnAiApi.ConnectionView connect(UUID userId, OwnAiApi.ConnectRequest request) {
        requireEnabled();
        ProviderCatalogue.Provider provider = provider(request.provider());
        Optional<Saved> saved = saved(userId);
        boolean sameProvider =
                saved.map(s -> s.provider().id().equals(provider.id())).orElse(false);

        URI base = address(provider, request.baseUrl());
        String key = blankToNull(request.apiKey());
        if (key == null && sameProvider) {
            key = saved.get().key();
        }
        if (key == null && provider.key() == ProviderCatalogue.KeyRule.REQUIRED) {
            throw badRequest(provider.label() + " needs an API key.");
        }
        if (blankToNull(request.apiKey()) != null
                && (key.chars().anyMatch(Character::isWhitespace) || key.length() < 8)) {
            throw badRequest("That key doesn't look right. Paste it again, with nothing around it.");
        }
        OwnAiApi.Models models = trimmed(request.models());

        Map<String, Abilities> checks = runCheck(provider, base, key, models);
        String newKey = key;
        String newKeyGiven = blankToNull(request.apiKey());

        return bound(userId, false, () -> {
            endAttempt(userId, request.attemptId(), Attempt.SAVED);
            // Asked again whenever the provider changes, so the consent names the one in use (FR-OWN-08).
            if (!sameProvider || !consents.isCurrent(userId, ConsentKind.OWN_AI)) {
                consents.grantBound(userId, ConsentKind.OWN_AI, request.consentVersion());
            }
            OwnAiConnection connection =
                    connections.findByUserId(userId).orElseGet(() -> new OwnAiConnection(UUID.randomUUID(), userId));
            connection.setProvider(
                    provider.id(), provider.selfHosted() ? cipher.encrypt(userId, URL_FIELD, base.toString()) : null);
            if (newKeyGiven != null) {
                connection.setKey(cipher.encrypt(userId, KEY_FIELD, newKey), newKey.substring(newKey.length() - 4));
            } else if (newKey == null) {
                connection.setKey(null, null);
            }
            connection.setModels(models.quick(), models.everyday(), models.strongest());
            connection.setWhenUnable(
                    OwnAiConnection.WhenUnable.valueOf(request.whenUnable().name()));
            connection.setChecks(Translation.JSON.writeValueAsString(checks), clock.instant());
            connection.recordOk(clock.instant());
            connections.save(connection);
            audit.record(userId, AuditActor.USER, AuditAction.OWN_AI_CONNECTED, ENTITY, connection.getId());
            log.info("Own AI connected: {}", provider.id());
            return view(userId, connection);
        });
    }

    /**
     * Cancels an attempt to connect while its check runs: it won't save, however the check ends. 409 when
     * it saved first.
     */
    public void cancel(UUID userId, UUID attemptId) {
        requireEnabled();
        bound(userId, false, () -> {
            endAttempt(userId, attemptId, Attempt.CANCELLED);
            return null;
        });
    }

    private enum Attempt {
        SAVED,
        CANCELLED
    }

    /** Ends the attempt, or fails with 409 when it had already ended the other way. */
    private void endAttempt(UUID userId, @Nullable UUID attemptId, Attempt outcome) {
        if (attemptId == null) {
            return;
        }
        connections.forgetAttempts(userId, clock.instant().minus(Duration.ofDays(1)));
        String attempt = attemptId.toString();
        if (connections.endAttempt(userId, attempt, outcome.name()) == 0
                && !connections.attemptOutcome(userId, attempt).orElse("").equals(outcome.name())) {
            String detail = outcome == Attempt.SAVED ? "Cancelled. Nothing was saved." : "It had already connected.";
            throw new ErrorResponseException(
                    HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail), null);
        }
    }

    /** Runs the check again on the saved connection (FR-OWN-03). */
    public OwnAiApi.ConnectionView recheck(UUID userId) {
        requireEnabled();
        Saved saved = saved(userId).orElseThrow(() -> new ErrorResponseException(HttpStatus.NOT_FOUND));
        Map<String, Abilities> checks = runCheck(saved.provider(), saved.base(), saved.key(), saved.models());
        return bound(userId, false, () -> {
            OwnAiConnection connection = connections.findByUserId(userId).orElseThrow();
            connection.setChecks(Translation.JSON.writeValueAsString(checks), clock.instant());
            connection.recordOk(clock.instant());
            return view(userId, connection);
        });
    }

    /** The models the provider lists for this key or the saved one, for the model pickers (FR-OWN-02). */
    public List<String> models(UUID userId, OwnAiApi.ModelsRequest request) {
        requireEnabled();
        ProviderCatalogue.Provider provider = provider(request.provider());
        URI base = address(provider, request.baseUrl());
        String key = blankToNull(request.apiKey());
        if (key == null) {
            key = saved(userId)
                    .filter(s -> s.provider().id().equals(provider.id()))
                    .map(Saved::key)
                    .orElse(null);
        }
        try {
            return client.models(new Target(provider, base, key, "", Abilities.UNCHECKED), properties.checkTimeout());
        } catch (OwnAiException e) {
            throw unprocessable(e);
        }
    }

    /** Erases the connection and its key at once, and withdraws the consent (FR-OWN-06, FR-OWN-08). */
    public void disconnect(UUID userId) {
        requireEnabled();
        bound(userId, false, () -> {
            connections.findByUserId(userId).ifPresent(connection -> {
                connections.delete(connection);
                connections.flush();
                audit.record(userId, AuditActor.USER, AuditAction.OWN_AI_DISCONNECTED, ENTITY, connection.getId());
                log.info("Own AI disconnected");
            });
            if (consents.isCurrent(userId, ConsentKind.OWN_AI)) {
                consents.withdrawBound(userId, ConsentKind.OWN_AI);
            }
            return null;
        });
    }

    // --- For the router ---

    /** The person's connection with its key decrypted, for one call; empty when they have none or it's off. */
    Optional<Saved> saved(UUID userId) {
        if (!properties.enabled()) {
            return Optional.empty();
        }
        return bound(
                userId,
                true,
                () -> connections.findByUserId(userId).flatMap(c -> {
                    Optional<ProviderCatalogue.Provider> provider = providers.find(c.getProvider());
                    if (provider.isEmpty()) {
                        log.warn("Own AI connection names a provider that's no longer offered; using Relentless's AI");
                        return Optional.empty();
                    }
                    URI base = c.getBaseUrl() == null
                            ? URI.create(provider.get().baseUrl())
                            : URI.create(cipher.decrypt(userId, URL_FIELD, c.getBaseUrl()));
                    String key = c.getApiKey() == null ? null : cipher.decrypt(userId, KEY_FIELD, c.getApiKey());
                    return Optional.of(new Saved(
                            provider.get(),
                            base,
                            key,
                            new OwnAiApi.Models(c.getQuickModel(), c.getEverydayModel(), c.getStrongestModel()),
                            OwnAiApi.WhenUnable.valueOf(c.getWhenUnable().name()),
                            abilities(c.getChecks()),
                            c.getLastOkAt()));
                }));
    }

    /** Whether the person has a connection that's in use. */
    boolean connected(UUID userId) {
        return properties.enabled()
                && bound(userId, true, () -> connections.findByUserId(userId).isPresent());
    }

    void recordOk(UUID userId, Instant lastOk) {
        Instant now = clock.instant();
        if (lastOk != null && lastOk.plus(OK_EVERY).isAfter(now)) {
            return;
        }
        bound(userId, false, () -> {
            connections.findByUserId(userId).ifPresent(c -> c.recordOk(now));
            return null;
        });
    }

    void recordFailure(UUID userId, OwnAiException.Reason reason) {
        bound(userId, false, () -> {
            connections.findByUserId(userId).ifPresent(c -> c.recordFailure(reason.name(), clock.instant()));
            return null;
        });
    }

    /**
     * A connection, decrypted for one call. Never logged: {@link #toString} leaves the key out.
     *
     * @param abilities each model's abilities from the last check
     */
    record Saved(
            ProviderCatalogue.Provider provider,
            URI base,
            String key,
            OwnAiApi.Models models,
            OwnAiApi.WhenUnable whenUnable,
            Map<String, Abilities> abilities,
            Instant lastOkAt) {

        String model(String tier) {
            return switch (tier) {
                case "quick" -> models.quick();
                case "strongest" -> models.strongest();
                default -> models.everyday();
            };
        }

        Abilities abilitiesOf(String model) {
            return abilities.getOrDefault(model, Abilities.UNCHECKED);
        }

        @Override
        public String toString() {
            return "Saved[" + provider.id() + "]";
        }
    }

    /**
     * What the export says about the connection: never the key or the address (FR-OWN-06). The
     * caller's transaction is bound to the user.
     */
    Optional<Map<String, Object>> exportBound(UUID userId) {
        return connections.findByUserId(userId).map(c -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("provider", c.getProvider());
            out.put("keyEndingIn", c.getKeyLast4());
            out.put("models", new OwnAiApi.Models(c.getQuickModel(), c.getEverydayModel(), c.getStrongestModel()));
            out.put("whenUnable", c.getWhenUnable().name());
            out.put("connectedAt", c.getCreatedAt());
            return out;
        });
    }

    // --- Helpers ---

    private Map<String, Abilities> runCheck(
            ProviderCatalogue.Provider provider, URI base, String key, OwnAiApi.Models models) {
        Map<String, Abilities> checks;
        try {
            checks = abilityCheck.check(
                    new Target(provider, base, key, models.everyday(), Abilities.UNCHECKED),
                    List.of(models.quick(), models.everyday(), models.strongest()));
        } catch (OwnAiException e) {
            throw unprocessable(e);
        }
        for (Map.Entry<String, Abilities> entry : checks.entrySet()) {
            if (!entry.getValue().answers()) {
                throw badRequest("The model " + entry.getKey() + " didn't answer. Choose another.");
            }
        }
        return checks;
    }

    private ProviderCatalogue.Provider provider(String id) {
        return providers.find(id).orElseThrow(() -> badRequest("There's no provider called " + id + "."));
    }

    private URI address(ProviderCatalogue.Provider provider, String given) {
        if (!provider.selfHosted()) {
            return URI.create(provider.baseUrl());
        }
        if (given == null || given.isBlank()) {
            throw badRequest("Give your server's https address, ending in /v1.");
        }
        try {
            String checked = addresses.checkUrl(given).toString();
            return URI.create(checked.endsWith("/") ? checked.substring(0, checked.length() - 1) : checked);
        } catch (OwnAiException e) {
            throw badRequest(e.getMessage());
        }
    }

    private static Map<String, Abilities> abilities(String checks) {
        if (checks == null) {
            return Map.of();
        }
        Map<String, Abilities> out = new LinkedHashMap<>();
        JsonNode tree = Translation.JSON.readTree(checks);
        for (Map.Entry<String, JsonNode> entry : tree.properties()) {
            JsonNode a = entry.getValue();
            out.put(
                    entry.getKey(),
                    new Abilities(
                            a.path("answers").asBoolean(false),
                            a.path("tools").asBoolean(false),
                            a.path("images").asBoolean(false),
                            a.path("structured").asBoolean(false)));
        }
        return out;
    }

    private OwnAiApi.ConnectionView view(UUID userId, OwnAiConnection c) {
        ProviderCatalogue.Provider provider = providers.find(c.getProvider()).orElse(null);
        String baseUrl = c.getBaseUrl() == null ? null : cipher.decrypt(userId, URL_FIELD, c.getBaseUrl());
        Map<String, Abilities> checks = abilities(c.getChecks());
        OwnAiApi.Models models = new OwnAiApi.Models(c.getQuickModel(), c.getEverydayModel(), c.getStrongestModel());
        return new OwnAiApi.ConnectionView(
                c.getProvider(),
                provider == null ? c.getProvider() : provider.label(),
                baseUrl,
                c.getKeyLast4(),
                models,
                OwnAiApi.WhenUnable.valueOf(c.getWhenUnable().name()),
                checks.isEmpty()
                        ? null
                        : new OwnAiApi.Checks(
                                ability(checks, models.quick()),
                                ability(checks, models.everyday()),
                                ability(checks, models.strongest())),
                c.getCheckedAt(),
                c.getLastOkAt(),
                c.getLastFailureCode() == null ? null : OwnAiException.Reason.valueOf(c.getLastFailureCode()),
                c.getLastFailureAt());
    }

    private static OwnAiApi.ModelAbilities ability(Map<String, Abilities> checks, String model) {
        Abilities a = checks.getOrDefault(model, Abilities.UNCHECKED);
        return new OwnAiApi.ModelAbilities(model, a.answers(), a.tools(), a.images(), a.structured());
    }

    private static OwnAiApi.ProviderView view(ProviderCatalogue.Provider p) {
        ProviderCatalogue.Suggested s = p.suggested();
        return new OwnAiApi.ProviderView(
                p.id(),
                p.label(),
                p.family(),
                p.selfHosted(),
                p.key() == ProviderCatalogue.KeyRule.REQUIRED,
                p.keyUrl(),
                p.documents(),
                new OwnAiApi.Models(nullToEmpty(s.quick()), nullToEmpty(s.everyday()), nullToEmpty(s.strongest())));
    }

    private <T> T bound(UUID userId, boolean readOnly, java.util.function.Supplier<T> work) {
        TransactionTemplate template = new TransactionTemplate(transactions.getTransactionManager());
        template.setReadOnly(readOnly);
        return template.execute(status -> {
            rowLevelSecurity.bindUser(userId);
            return work.get();
        });
    }

    private void requireEnabled() {
        if (!properties.enabled()) {
            throw new ErrorResponseException(HttpStatus.NOT_FOUND);
        }
    }

    private static ErrorResponseException badRequest(String detail) {
        return new ErrorResponseException(
                HttpStatus.BAD_REQUEST, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail), null);
    }

    /** The provider refused or failed: 422, with the reason and words that name the provider (FR-OWN-05). */
    private static ErrorResponseException unprocessable(OwnAiException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setProperty("reason", e.reason().name());
        return new ErrorResponseException(HttpStatus.UNPROCESSABLE_CONTENT, problem, null);
    }

    private static OwnAiApi.Models trimmed(OwnAiApi.Models models) {
        return new OwnAiApi.Models(
                models.quick().strip(),
                models.everyday().strip(),
                models.strongest().strip());
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
