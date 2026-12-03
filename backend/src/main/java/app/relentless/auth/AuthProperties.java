package app.relentless.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

/** Authentication settings ({@code relentless.auth} in application.yml). */
@Validated
@ConfigurationProperties("relentless.auth")
public record AuthProperties(
        @NotNull @Valid JwtSettings jwt,
        @NotNull Duration refreshTokenTtl,
        @NotNull Duration webRefreshTokenTtl,
        @NotNull Duration refreshReuseGrace,
        @NotNull Duration inviteTtl,
        @NotNull @Valid Argon2Settings argon2,
        @NotNull @Valid RateLimitSettings rateLimit,
        @NotNull @Valid GoogleSettings google,
        @NotNull @Valid AppleSettings apple) {

    /**
     * @param signingKey base64 HMAC key of at least 64 bytes, from {@code JWT_SIGNING_KEY}
     * @param allowEphemeralKey if no key is set, use a random one for this run (local and tests only)
     */
    public record JwtSettings(
            @NotBlank String issuer,
            @NotBlank String audience,
            @NotNull Duration accessTokenTtl,
            String signingKey,
            boolean allowEphemeralKey) {

        @Override
        public String toString() {
            return "JwtSettings[issuer=" + issuer + ", audience=" + audience + ", accessTokenTtl=" + accessTokenTtl
                    + ", signingKey=***, allowEphemeralKey=" + allowEphemeralKey + "]";
        }
    }

    /** Argon2id cost parameters. The defaults follow the OWASP Password Storage Cheat Sheet. */
    public record Argon2Settings(
            @Positive int memoryKib,
            @Positive int iterations,
            @Positive int parallelism) {}

    /**
     * Failed attempts allowed per window before sign-in is refused, per account (normalised email) and
     * per client address. Held in memory on each instance.
     */
    public record RateLimitSettings(
            @NotNull Duration window,
            @Positive int maxFailuresPerAccount,
            @Positive int maxFailuresPerAddress) {}

    /**
     * Sign in with Google (FR-ACC-01).
     *
     * @param clientIds the OAuth client IDs Google ID tokens must be issued for (their {@code aud}):
     *     the web client the app names as its server client, from {@code GOOGLE_OAUTH_CLIENT_ID}.
     *     Not secret. With none, Google sign-in answers 503.
     * @param jwkSetUri where Google publishes the keys that sign its ID tokens
     */
    public record GoogleSettings(
            List<String> clientIds, @NotBlank String jwkSetUri) {

        public List<String> clientIds() {
            return clientIds == null
                    ? List.of()
                    : clientIds.stream()
                            .map(String::strip)
                            .filter(id -> !id.isEmpty())
                            .toList();
        }
    }

    /**
     * Sign in with Apple (FR-IOS-02, D33).
     *
     * @param clientIds what Apple ID tokens must be issued for (their {@code aud}): the iPhone app's
     *     bundle ID. Not secret.
     * @param issuer Apple's issuer, {@code https://appleid.apple.com}
     * @param jwkSetUri where Apple publishes the keys that sign its ID tokens
     * @param tokenUri where an authorisation code is swapped for Apple's refresh token
     * @param revokeUri where Apple's tokens are revoked when an account is deleted
     * @param teamId the Apple Developer team, from {@code APPLE_TEAM_ID}
     * @param keyId the Sign in with Apple key's id, from {@code APPLE_SIWA_KEY_ID}
     * @param privateKey that key (PEM, PKCS #8), from Secret Manager through {@code APPLE_SIWA_KEY}
     */
    public record AppleSettings(
            List<String> clientIds,
            @NotBlank String issuer,
            @NotBlank String jwkSetUri,
            @NotBlank String tokenUri,
            @NotBlank String revokeUri,
            String teamId,
            String keyId,
            String privateKey) {

        public List<String> clientIds() {
            return clientIds == null
                    ? List.of()
                    : clientIds.stream()
                            .map(String::strip)
                            .filter(id -> !id.isEmpty())
                            .toList();
        }

        /** Whether the server can sign in with Apple and revoke Apple's tokens later. */
        public boolean configured() {
            return !clientIds().isEmpty()
                    && StringUtils.hasText(teamId)
                    && StringUtils.hasText(keyId)
                    && StringUtils.hasText(privateKey);
        }

        @Override
        public String toString() {
            return "AppleSettings[clientIds=" + clientIds() + ", teamId=" + teamId + ", keyId=" + keyId
                    + ", privateKey=***]";
        }
    }
}
