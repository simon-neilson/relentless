package app.relentless.auth;

import app.relentless.common.crypto.SealingBackfill;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.common.demo.DemoUsers;
import app.relentless.demo.DemoService;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sign-in sessions and their tokens (FR-ACC-02, SPEC §9.3).
 *
 * <p>A session is a family of refresh tokens. Every refresh revokes the token used and issues a new
 * one in the same family. Presenting a revoked token again means it was probably copied, so the
 * whole family is revoked, which also ends its access tokens ({@link SessionValidator}). The
 * exception is a retry within {@code refresh-reuse-grace} of the swap, while the session is live.
 */
@Service
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);

    private final RefreshTokenRepository refreshTokens;
    private final AuthLookup lookup;
    private final AccessTokens accessTokens;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final AuthProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final SealingBackfill sealing;
    private final DemoUsers demoUsers;
    private final ObjectProvider<DemoService> demos;

    SessionService(
            RefreshTokenRepository refreshTokens,
            AuthLookup lookup,
            AccessTokens accessTokens,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            AuthProperties properties,
            Clock clock,
            ApplicationEventPublisher events,
            SealingBackfill sealing,
            DemoUsers demoUsers,
            ObjectProvider<DemoService> demos) {
        this.refreshTokens = refreshTokens;
        this.lookup = lookup;
        this.accessTokens = accessTokens;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.events = events;
        this.sealing = sealing;
        this.demoUsers = demoUsers;
        this.demos = demos;
    }

    /** Starts a new phone app session for a user who has just proved who they are. */
    @Transactional(propagation = Propagation.MANDATORY)
    TokenResponse start(UUID userId) {
        return start(userId, SessionKind.APP, null);
    }

    /**
     * Starts a new session of the given kind for a user who has just proved who they are.
     *
     * @param device what signed in, such as "Chrome on macOS", or null when it isn't known
     */
    @Transactional(propagation = Propagation.MANDATORY)
    TokenResponse start(UUID userId, SessionKind kind, String device) {
        return issueTokens(userId, UUID.randomUUID(), kind, device);
    }

    /** Renews a phone app session. A web session's token is refused here. */
    @Transactional(noRollbackFor = RefreshTokenReusedException.class)
    public TokenResponse refresh(String rawRefreshToken) {
        return refresh(rawRefreshToken, false).tokens();
    }

    /**
     * Renews a session of the web client ({@code web} true) or the phone app. A token from the
     * other kind of session is refused, so a web token never travels in a request body. Reuse
     * revokes the session, and that revocation must commit even though the call fails.
     */
    @Transactional(noRollbackFor = RefreshTokenReusedException.class)
    public Renewed refresh(String rawRefreshToken, boolean web) {
        byte[] hash = OpaqueTokens.sha256(rawRefreshToken);
        UUID userId = lookup.userIdByRefreshTokenHash(hash).orElseThrow(InvalidRefreshTokenException::new);
        if (demoUsers.isDemo(userId)) {
            // A demo's simulated sources fill in what they'd have sent since; one left for days moves
            // to a new account, taking this session with it (FR-ACC-12).
            userId = demos.getObject().keepCurrent(userId);
        }
        rowLevelSecurity.bindUser(userId);
        RefreshToken current =
                refreshTokens.findByUserIdAndTokenHash(userId, hash).orElseThrow(InvalidRefreshTokenException::new);
        if (current.kind().isWeb() != web) {
            throw new InvalidRefreshTokenException();
        }
        Instant now = clock.instant();

        if (current.isRevoked() && isRetry(current, now)) {
            log.info("Refresh token used again within the grace period; session {} kept", current.getFamilyId());
            return new Renewed(
                    issueTokens(userId, current.getFamilyId(), current.kind(), current.getDevice()), current.kind());
        }
        if (current.isRevoked()) {
            refreshTokens.revokeFamily(userId, current.getFamilyId(), now);
            events.publishEvent(new SessionEnded(userId, current.getFamilyId()));
            audit.record(
                    userId, AuditActor.SYSTEM, AuditAction.AUTH_REFRESH_TOKEN_REUSED, "session", current.getFamilyId());
            log.warn("Refresh token reused; revoked session {} of user {}", current.getFamilyId(), userId);
            throw new RefreshTokenReusedException();
        }
        if (current.isExpired(now)) {
            throw new InvalidRefreshTokenException();
        }

        current.revoke(now);
        return new Renewed(
                issueTokens(userId, current.getFamilyId(), current.kind(), current.getDevice()), current.kind());
    }

    /** New tokens for a renewed session, and what kind of session it is. */
    public record Renewed(TokenResponse tokens, SessionKind kind) {}

    /** Ends the session the refresh token belongs to. Unknown tokens are ignored. */
    @Transactional
    public void logout(String rawRefreshToken) {
        byte[] hash = OpaqueTokens.sha256(rawRefreshToken);
        Optional<UUID> userId = lookup.userIdByRefreshTokenHash(hash);
        if (userId.isEmpty()) {
            return;
        }
        rowLevelSecurity.bindUser(userId.get());
        refreshTokens.findByUserIdAndTokenHash(userId.get(), hash).ifPresent(token -> {
            refreshTokens.revokeFamily(userId.get(), token.getFamilyId(), clock.instant());
            events.publishEvent(new SessionEnded(userId.get(), token.getFamilyId()));
            audit.record(userId.get(), AuditActor.USER, AuditAction.AUTH_LOGGED_OUT, "session", token.getFamilyId());
        });
    }

    /** Every phone and browser signed in to the account: the one asking, then the most recently used (FR-WEB-04). */
    @Transactional(readOnly = true)
    public List<SignedInDevice> devices(UUID userId, UUID currentSessionId) {
        rowLevelSecurity.bindUser(userId);
        Map<UUID, RefreshToken> newest = new HashMap<>();
        for (RefreshToken token : refreshTokens.findLive(userId, clock.instant())) {
            newest.merge(token.getFamilyId(), token, (a, b) -> a.getCreatedAt().isAfter(b.getCreatedAt()) ? a : b);
        }
        if (newest.isEmpty()) {
            return List.of();
        }
        Map<UUID, Instant> signedIn = new HashMap<>();
        for (Object[] row : refreshTokens.signedInAt(userId, List.copyOf(newest.keySet()))) {
            signedIn.put((UUID) row[0], (Instant) row[1]);
        }
        return newest.values().stream()
                .map(token -> device(token, signedIn.get(token.getFamilyId()), currentSessionId))
                .sorted(Comparator.comparing(SignedInDevice::current)
                        .thenComparing(SignedInDevice::lastUsedAt)
                        .reversed())
                .toList();
    }

    /**
     * Signs one of the account's phones or browsers out, ending its session at once. False when the
     * account has no such session still signed in.
     */
    @Transactional
    public boolean signOut(UUID userId, UUID sessionId) {
        rowLevelSecurity.bindUser(userId);
        boolean ended = refreshTokens.revokeFamily(userId, sessionId, clock.instant()) > 0;
        if (ended) {
            events.publishEvent(new SessionEnded(userId, sessionId));
            audit.record(userId, AuditActor.USER, AuditAction.AUTH_LOGGED_OUT, "session", sessionId);
        }
        return ended;
    }

    private static SignedInDevice device(RefreshToken token, Instant signedInAt, UUID currentSessionId) {
        boolean web = token.kind().isWeb();
        String label = token.getDevice() != null ? token.getDevice() : web ? "A browser" : "Phone app";
        return new SignedInDevice(
                token.getFamilyId(),
                web ? SignedInDevice.Kind.WEB : SignedInDevice.Kind.APP,
                label,
                signedInAt != null ? signedInAt : token.getCreatedAt(),
                token.getCreatedAt(),
                token.getFamilyId().equals(currentSessionId));
    }

    /**
     * A token swapped moments ago, whose session is still live, being presented again is a retry,
     * not theft: the response with its successor was lost, or two processes on the phone renewed at
     * once. Signing out or detected reuse revokes the whole session, so this never revives one.
     */
    private boolean isRetry(RefreshToken token, Instant now) {
        return !token.getRevokedAt().plus(properties.refreshReuseGrace()).isBefore(now)
                && lookup.isSessionActive(token.getFamilyId());
    }

    private TokenResponse issueTokens(UUID userId, UUID sessionId, SessionKind kind, String device) {
        // Someone using the app is when their waiting values get encrypted (FR-KEY-14).
        sealing.sealSoon(userId);
        String refreshToken = OpaqueTokens.newRefreshToken();
        Duration ttl = kind.isWeb() ? properties.webRefreshTokenTtl() : properties.refreshTokenTtl();
        refreshTokens.save(new RefreshToken(
                UUID.randomUUID(),
                userId,
                OpaqueTokens.sha256(refreshToken),
                sessionId,
                clock.instant().plus(ttl),
                kind,
                device));
        return new TokenResponse(
                accessTokens.issue(userId, sessionId),
                "Bearer",
                accessTokens.ttl().toSeconds(),
                refreshToken,
                ttl.toSeconds());
    }
}
