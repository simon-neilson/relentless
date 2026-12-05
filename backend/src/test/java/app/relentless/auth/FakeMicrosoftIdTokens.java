package app.relentless.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Stands in for Microsoft in integration tests, so no test calls Microsoft. An ID token is {@code
 * fake-microsoft|<subject>|<email>|<verified>|<nonce>}, made by {@link #token}; anything else, or a
 * nonce that doesn't match, is refused. {@link MicrosoftJwksIdTokenVerifierTest} covers the real one.
 */
public final class FakeMicrosoftIdTokens implements MicrosoftIdTokenVerifier {

    private static final String PREFIX = "fake-microsoft";

    public static String token(String subject, String email, boolean emailVerified, String nonce) {
        return String.join("|", PREFIX, subject, email, Boolean.toString(emailVerified), nonce);
    }

    @Override
    public MicrosoftIdentity verify(String idToken, String nonce) {
        String[] parts = idToken == null ? new String[0] : idToken.split("\\|", -1);
        if (parts.length != 5 || !parts[0].equals(PREFIX) || !parts[4].equals(nonce)) {
            throw new InvalidMicrosoftTokenException();
        }
        return new MicrosoftIdentity(parts[1], parts[2].isEmpty() ? null : parts[2], Boolean.parseBoolean(parts[3]));
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Config {

        @Bean
        @Primary
        FakeMicrosoftIdTokens fakeMicrosoftIdTokens() {
            return new FakeMicrosoftIdTokens();
        }
    }
}
