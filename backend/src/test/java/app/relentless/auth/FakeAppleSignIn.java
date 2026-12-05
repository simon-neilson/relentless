package app.relentless.auth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Stands in for Apple in integration tests, so no test calls Apple. An ID token is
 * {@code fake-apple|<subject>|<email>|<verified>|<relay>|<nonce>}, made by {@link #token}; anything
 * else, or a nonce that doesn't match, is refused. An authorisation code {@code code-<x>} swaps for
 * the refresh token {@code refresh-<x>}, and revocations are recorded. {@link
 * AppleJwksIdTokenVerifierTest} and {@link AppleTokenClientTest} cover the real ones.
 */
public final class FakeAppleSignIn implements AppleIdTokenVerifier, AppleTokens {

    public static final String NONCE = "test-nonce";
    private static final String PREFIX = "fake-apple";

    private final List<String> revoked = Collections.synchronizedList(new ArrayList<>());
    private volatile boolean available = true;

    public static String token(String subject, String email) {
        return token(subject, email, true, false);
    }

    public static String token(String subject, String email, boolean emailVerified, boolean privateRelay) {
        return token(subject, email, emailVerified, privateRelay, NONCE);
    }

    /** A token for Apple's web sign-in, carrying the nonce the server sent Apple. */
    public static String token(
            String subject, String email, boolean emailVerified, boolean privateRelay, String nonce) {
        return String.join(
                "|", PREFIX, subject, email, Boolean.toString(emailVerified), Boolean.toString(privateRelay), nonce);
    }

    @Override
    public AppleIdentity verify(String identityToken, String rawNonce) {
        String[] parts = identityToken.split("\\|", -1);
        // Apple's web sign-in is given the nonce's SHA-256, which the browser tests only see.
        boolean nonceMatches = parts.length == 6
                && (parts[5].equals(rawNonce) || parts[5].equals(AppleJwksIdTokenVerifier.sha256Hex(rawNonce)));
        if (parts.length != 6 || !parts[0].equals(PREFIX) || !nonceMatches) {
            throw new InvalidAppleTokenException();
        }
        return new AppleIdentity(
                parts[1],
                "app.relentless",
                parts[2].isEmpty() ? null : parts[2],
                Boolean.parseBoolean(parts[3]),
                Boolean.parseBoolean(parts[4]));
    }

    @Override
    public boolean available() {
        return available;
    }

    public void setAvailable(boolean available) {
        this.available = available;
    }

    @Override
    public Optional<String> refreshToken(String clientId, String authorizationCode, String redirectUri) {
        return authorizationCode.startsWith("code-")
                ? Optional.of("refresh-" + authorizationCode.substring("code-".length()))
                : Optional.empty();
    }

    @Override
    public boolean revoke(String refreshToken) {
        revoked.add(refreshToken);
        return true;
    }

    public List<String> revoked() {
        return List.copyOf(revoked);
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        /** One bean for both, so it's the one primary candidate for each. */
        @Bean
        @Primary
        FakeAppleSignIn fakeAppleSignIn() {
            return new FakeAppleSignIn();
        }
    }
}
