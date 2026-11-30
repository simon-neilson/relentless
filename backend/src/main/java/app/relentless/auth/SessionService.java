package app.relentless.auth;

import app.relentless.common.db.RowLevelSecurity;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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

    SessionService(
            RefreshTokenRepository refreshTokens,
            AuthLookup lookup,
            AccessTokens accessTokens,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            AuthProperties properties,
            Clock clock) {
        this.refreshTokens = refreshTokens;
        this.lookup = lookup;
        this.accessTokens = accessTokens;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    /** Starts a new session for a user who has just proved who they are. */
    @Transactional(propagation = Propagation.MANDATORY)
    TokenResponse start(UUID userId) {
        return issueTokens(userId, UUID.randomUUID());
    }

    /** Reuse revokes the session, and that revocation must commit even though the call fails. */
    @Transactional(noRollbackFor = RefreshTokenReusedException.class)
    public TokenResponse refresh(String rawRefreshToken) {
        byte[] hash = OpaqueTokens.sha256(rawRefreshToken);
        UUID userId = lookup.userIdByRefreshTokenHash(hash).orElseThrow(InvalidRefreshTokenException::new);
        rowLevelSecurity.bindUser(userId);
        RefreshToken current =
                refreshTokens.findByUserIdAndTokenHash(userId, hash).orElseThrow(InvalidRefreshTokenException::new);
        Instant now = clock.instant();

        if (current.isRevoked() && isRetry(current, now)) {
            log.info("Refresh token used again within the grace period; session {} kept", current.getFamilyId());
            return issueTokens(userId, current.getFamilyId());
        }
        if (current.isRevoked()) {
            refreshTokens.revokeFamily(userId, current.getFamilyId(), now);
            audit.record(
                    userId, AuditActor.SYSTEM, AuditAction.AUTH_REFRESH_TOKEN_REUSED, "session", current.getFamilyId());
            log.warn("Refresh token reused; revoked session {} of user {}", current.getFamilyId(), userId);
            throw new RefreshTokenReusedException();
        }
        if (current.isExpired(now)) {
            throw new InvalidRefreshTokenException();
        }

        current.revoke(now);
        return issueTokens(userId, current.getFamilyId());
    }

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
            audit.record(userId.get(), AuditActor.USER, AuditAction.AUTH_LOGGED_OUT, "session", token.getFamilyId());
        });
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

    private TokenResponse issueTokens(UUID userId, UUID sessionId) {
        String refreshToken = OpaqueTokens.newRefreshToken();
        refreshTokens.save(new RefreshToken(
                UUID.randomUUID(),
                userId,
                OpaqueTokens.sha256(refreshToken),
                sessionId,
                clock.instant().plus(properties.refreshTokenTtl())));
        return new TokenResponse(
                accessTokens.issue(userId, sessionId),
                "Bearer",
                accessTokens.ttl().toSeconds(),
                refreshToken,
                properties.refreshTokenTtl().toSeconds());
    }
}
